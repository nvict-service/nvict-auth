#!/usr/bin/env python3
"""NVict Auth - synchronisatie via de NAS.

Bewaart de versleutelde kluis van NVict Auth, zodat telefoon en pc dezelfde codes hebben.
De server kan de kluis zelf niet lezen: de sleutel om te ontcijferen komt uit de koppelcode
en die staat alleen op de toestellen. Hier staat alleen een afgeleide controlesleutel waarmee
de server nagaat dat een aanvraag van een gekoppeld toestel komt.

Alleen bedoeld voor het thuisnetwerk en VPN: aanvragen van andere adressen worden geweigerd.
Zet deze poort NIET open in de router en NIET achter de reverse proxy.

Alleen de standaardbibliotheek van Python; geen extra pakketten.
"""
import base64
import hashlib
import hmac
import ipaddress
import json
import os
import re
import sys
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

APP = "nvict-auth-sync"
VERSION = 1
PORT = int(os.environ.get("PORT", "8477"))
BIND = os.environ.get("BIND", "0.0.0.0")
DATA_DIR = os.environ.get("DATA_DIR", "/data")
# Netwerken die mogen aanvragen: thuisnetwerk, VPN en de NAS zelf
ALLOW = os.environ.get(
    "ALLOW",
    "127.0.0.0/8,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16,100.64.0.0/10,::1/128,fc00::/7,fe80::/10",
)
MAX_BODY = int(os.environ.get("MAX_BODY", str(32 * 1024 * 1024)))
MAX_SKEW = int(os.environ.get("MAX_SKEW", "300"))  # seconden verschil tussen de klokken
KEEP_HISTORY = int(os.environ.get("KEEP_HISTORY", "30"))

NETWORKS = [ipaddress.ip_network(n.strip()) for n in ALLOW.split(",") if n.strip()]
KEY_FILE = os.path.join(DATA_DIR, "auth.key")
VAULT_FILE = os.path.join(DATA_DIR, "vault.json")
HISTORY_DIR = os.path.join(DATA_DIR, "history")
LOCK = threading.Lock()
HEX64 = re.compile(r"^[0-9a-f]{64}$")


def log(text):
    sys.stdout.write(time.strftime("%Y-%m-%d %H:%M:%S ") + text + "\n")
    sys.stdout.flush()


def allowed(address):
    try:
        ip = ipaddress.ip_address(address.split("%")[0])
    except ValueError:
        return False
    if ip.version == 6 and ip.ipv4_mapped is not None:
        ip = ip.ipv4_mapped
    return any(ip.version == net.version and ip in net for net in NETWORKS)


def write_atomic(path, text):
    tmp = path + ".tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        f.write(text)
        f.flush()
        os.fsync(f.fileno())
    os.replace(tmp, path)


def read_key():
    try:
        with open(KEY_FILE, "r", encoding="utf-8") as f:
            key = f.read().strip()
        return key if HEX64.match(key) else None
    except FileNotFoundError:
        return None


def read_vault():
    try:
        with open(VAULT_FILE, "r", encoding="utf-8") as f:
            vault = json.load(f)
        return {"rev": int(vault["rev"]), "data": str(vault["data"])}
    except FileNotFoundError:
        return None


def store_vault(rev, data):
    os.makedirs(HISTORY_DIR, exist_ok=True)
    text = json.dumps({"rev": rev, "data": data, "saved": int(time.time())})
    write_atomic(VAULT_FILE, text)
    write_atomic(os.path.join(HISTORY_DIR, "vault-%08d.json" % rev), text)
    old = sorted(n for n in os.listdir(HISTORY_DIR) if n.startswith("vault-") and n.endswith(".json"))
    for name in old[:-KEEP_HISTORY] if KEEP_HISTORY > 0 else []:
        try:
            os.remove(os.path.join(HISTORY_DIR, name))
        except OSError:
            pass


class Handler(BaseHTTPRequestHandler):
    server_version = "NVictAuthSync/%d" % VERSION
    sys_version = ""
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):  # eigen regels, zonder inhoud
        pass

    def reply(self, code, obj):
        body = json.dumps(obj).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def body(self):
        try:
            length = int(self.headers.get("Content-Length") or "0")
        except ValueError:
            length = -1
        if length < 0 or length > MAX_BODY:
            return None
        return self.rfile.read(length) if length else b""

    def signed(self, body):
        """Controleert de handtekening van een gekoppeld toestel."""
        key = read_key()
        if key is None:
            self.reply(409, {"error": "not_paired"})
            return False
        stamp = self.headers.get("X-NVA-Time", "")
        sign = self.headers.get("X-NVA-Sign", "").lower()
        try:
            skew = abs(int(stamp) - int(time.time()))
        except ValueError:
            skew = MAX_SKEW + 1
        text = "\n".join([self.command, self.path, stamp, hashlib.sha256(body).hexdigest()])
        good = hmac.new(bytes.fromhex(key), text.encode("utf-8"), hashlib.sha256).hexdigest()
        if not HEX64.match(sign) or not hmac.compare_digest(good, sign):
            time.sleep(0.5)
            log("geweigerd (handtekening) %s %s van %s" % (self.command, self.path, self.client_address[0]))
            self.reply(401, {"error": "bad_signature"})
            return False
        if skew > MAX_SKEW:
            self.reply(401, {"error": "clock", "time": int(time.time())})
            return False
        return True

    def handle_request(self):
        if not allowed(self.client_address[0]):
            log("geweigerd (adres) %s" % self.client_address[0])
            self.reply(403, {"error": "address_not_allowed"})
            return
        body = self.body()
        if body is None:
            self.close_connection = True
            self.reply(413, {"error": "too_large"})
            return
        route = (self.command, self.path)

        if route == ("GET", "/health"):
            self.reply(200, {"ok": True, "app": APP, "version": VERSION, "paired": read_key() is not None})
            return

        if route == ("POST", "/setup"):
            # Eerste toestel: legt de controlesleutel vast. Daarna alleen dezelfde sleutel (zelfde koppelcode).
            try:
                key = str(json.loads(body.decode("utf-8")).get("authKey", "")).lower()
            except (ValueError, AttributeError):
                key = ""
            if not HEX64.match(key):
                self.reply(400, {"error": "bad_key"})
                return
            with LOCK:
                current = read_key()
                if current is None:
                    os.makedirs(DATA_DIR, exist_ok=True)
                    write_atomic(KEY_FILE, key)
                    try:
                        os.chmod(KEY_FILE, 0o600)  # alleen de server zelf hoeft de controlesleutel te lezen
                    except OSError:
                        pass
                    log("gekoppeld door %s" % self.client_address[0])
                    self.reply(200, {"ok": True, "paired": "new"})
                elif hmac.compare_digest(current, key):
                    self.reply(200, {"ok": True, "paired": "same"})
                else:
                    time.sleep(0.5)
                    self.reply(409, {"error": "already_paired"})
            return

        if route == ("GET", "/status"):
            if self.signed(body):
                vault = read_vault()
                self.reply(200, {"rev": vault["rev"] if vault else 0})
            return

        if route == ("GET", "/vault"):
            if self.signed(body):
                vault = read_vault()
                if vault is None:
                    self.reply(404, {"error": "empty", "rev": 0})
                else:
                    self.reply(200, vault)
            return

        if route == ("PUT", "/vault"):
            if not self.signed(body):
                return
            try:
                obj = json.loads(body.decode("utf-8"))
                base = int(obj["base"])
                data = obj["data"]
                if not isinstance(data, str) or not data:
                    raise ValueError("data")
                base64.b64decode(data, validate=True)
            except (ValueError, KeyError, TypeError):
                self.reply(400, {"error": "bad_request"})
                return
            with LOCK:
                vault = read_vault()
                rev = vault["rev"] if vault else 0
                if base != rev:
                    # Een ander toestel was eerder: eerst ophalen en samenvoegen
                    self.reply(409, {"error": "conflict", "rev": rev})
                    return
                store_vault(rev + 1, data)
            log("kluis bijgewerkt naar versie %d door %s" % (rev + 1, self.client_address[0]))
            self.reply(200, {"rev": rev + 1})
            return

        self.reply(404, {"error": "not_found"})

    def do_GET(self):
        self.handle_request()

    def do_POST(self):
        self.handle_request()

    def do_PUT(self):
        self.handle_request()


def main():
    os.makedirs(DATA_DIR, exist_ok=True)
    server = ThreadingHTTPServer((BIND, PORT), Handler)
    server.daemon_threads = True
    log("%s versie %d luistert op %s:%d, gegevens in %s" % (APP, VERSION, BIND, PORT, DATA_DIR))
    log("toegestane netwerken: %s" % ALLOW)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass


if __name__ == "__main__":
    main()
