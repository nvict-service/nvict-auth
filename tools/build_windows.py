#!/usr/bin/env python3
"""Bouwt de programmamap van NVict Auth voor Windows: dist/NVict_Auth/NVict Auth.exe.

Wordt aangeroepen door _nvict_build (build_command in app_meta.yaml) in plaats van PyInstaller. Draait de tests
van de kern en ":desktop:createDistributable" met Gradle en kopieert de uitkomst naar dist/. De versie komt uit
NVICT_APP_VERSION (anders version.py). Nodig op de pc: JDK 17 (met jpackage); de Android SDK is niet nodig.
"""
from __future__ import annotations

import glob
import os
import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
APP_DIR = ROOT / "desktop" / "build" / "compose" / "binaries" / "main" / "app" / "NVict Auth"
TARGET = ROOT / "dist" / "NVict_Auth"
EXE = "NVict Auth.exe"


def _is_jdk17(path: Path) -> bool:
    if not (path / "bin" / "jpackage.exe").is_file():
        return False
    try:
        text = (path / "release").read_text(encoding="utf-8", errors="replace")
    except OSError:
        return False
    return 'JAVA_VERSION="17' in text


def find_jdk() -> Path | None:
    """JDK 17 met jpackage: NVICT_JDK, JAVA_HOME, of een bekende plek op de pc."""
    candidates: list[str] = []
    for name in ("NVICT_JDK", "JAVA_HOME"):
        if os.environ.get(name):
            candidates.append(os.environ[name])
    home = os.path.expanduser("~")
    for pattern in (
        r"C:\Program Files\Eclipse Adoptium\jdk-17*",
        r"C:\Program Files\Java\jdk-17*",
        r"C:\Program Files\Microsoft\jdk-17*",
        r"C:\Program Files\Zulu\zulu-17*",
        os.path.join(home, ".jdks", "*17*"),
        os.path.join(home, ".gradle", "jdks", "*17*"),
        os.path.join(home, ".gradle", "jdks", "*17*", "*"),
    ):
        candidates += sorted(glob.glob(pattern), reverse=True)
    for candidate in candidates:
        path = Path(candidate)
        if _is_jdk17(path):
            return path
    return None


def main() -> int:
    if os.name != "nt":
        print("[!] Het Windows-programma kan alleen op Windows gebouwd worden.")
        return 1
    jdk = find_jdk()
    if jdk is None:
        print("[!] Geen JDK 17 gevonden (nodig voor Gradle en jpackage).")
        print("    Installeer hem eenmalig:  winget install EclipseAdoptium.Temurin.17.JDK")
        print("    of zet NVICT_JDK op de map van een JDK 17.")
        return 1
    env = dict(os.environ)
    env["JAVA_HOME"] = str(jdk)
    env["PATH"] = str(jdk / "bin") + os.pathsep + env.get("PATH", "")
    env["NVICT_DESKTOP_ONLY"] = "1"
    print(f"  JDK: {jdk}")
    print(f"  Versie: {env.get('NVICT_APP_VERSION', '(uit version.py)')}")

    cmd = [str(ROOT / "gradlew.bat"), "--no-daemon", ":core:test", ":desktop:createDistributable"]
    print("  $ " + " ".join(cmd))
    if subprocess.call(cmd, cwd=str(ROOT), env=env) != 0:
        print("[!] Gradle is mislukt.")
        return 1
    if not (APP_DIR / EXE).is_file():
        print(f"[!] Programmamap niet gevonden: {APP_DIR}")
        return 1
    if TARGET.exists():
        shutil.rmtree(TARGET)
    TARGET.parent.mkdir(parents=True, exist_ok=True)
    shutil.copytree(APP_DIR, TARGET)
    print(f"  OK: {TARGET / EXE}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
