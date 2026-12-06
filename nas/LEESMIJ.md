# NVict Auth — synchronisatie via de NAS

Een kleine server die de **versleutelde** kluis van NVict Auth bewaart, zodat je toestellen dezelfde codes hebben.
De NAS kan de kluis niet lezen: de sleutel zit in de koppelcode en die staat alleen op je toestellen.

## Installeren (Synology, Container Manager)

1. Maak in File Station de map `docker/nvict-auth` en zet daar `server.py` en `docker-compose.yml` in.
   Maak in die map ook een lege map `data` (Synology maakt die niet zelf aan; zonder die map start de container niet:
   "Bind mount failed: … data does not exist").
2. Container Manager › **Project** › **Maken**: naam `nvict-auth`, pad = de map `docker/nvict-auth`,
   "bestaande docker-compose.yml gebruiken". Volgende stappen overslaan (geen webportaal) en starten.
3. Controleren: open op een pc in het thuisnetwerk `http://<adres van de NAS>:8477/health`.
   Je ziet dan `{"ok": true, "app": "nvict-auth-sync", ...}`.

## Belangrijk

- Poort **8477 niet doorsturen** in de router en **niet** in de reverse proxy van DSM zetten.
  De server weigert zelf ook elk adres buiten het thuisnetwerk en VPN.
- Staat de firewall van DSM aan, laat poort 8477 dan alleen toe vanaf het thuisnetwerk en het VPN-bereik.
- Wil je dat de server maar op één adres van de NAS luistert, vul dat dan in bij `BIND` in `docker-compose.yml`.

## Koppelen

- **Eerste toestel:** NVict Auth › Instellingen › Synchroniseren met de NAS › Instellen › adres van de NAS
  › "Dit is het eerste toestel". De app maakt een koppelcode en legt de koppeling op de NAS vast.
- **Volgend toestel:** zelfde scherm, "Ik heb een koppelcode", en de code overnemen van het eerste toestel
  (Instellingen › Koppelcode tonen).

## Gegevens en herstel

- Alles staat in de map `data`: `auth.key` (controlesleutel, geen leessleutel), `vault.json` (de versleutelde kluis)
  en `history/` met de laatste 30 versies. Die map kan gewoon mee in Hyper Backup.
- **Opnieuw beginnen** (koppelcode kwijt of nieuwe koppeling): stop het project, verwijder `data/auth.key`
  (en `data/vault.json` als je met een nieuwe koppelcode begint), start opnieuw en koppel het eerste toestel opnieuw.
  De codes op je toestellen blijven staan.
- Een oudere versie terugzetten: stop het project, kopieer een bestand uit `history/` over `vault.json`, start opnieuw.
  Toestellen voegen samen (per code wint de laatste wijziging), dus dit haalt geen latere wijzigingen weg.

## Techniek in het kort

- Alleen de standaardbibliotheek van Python, geen extra pakketten. Container zonder schrijfrechten buiten `data`.
- Aanvragen zijn ondertekend (HMAC-SHA256 met tijdstempel) met een sleutel die uit de koppelcode komt;
  de kluis zelf is versleuteld met AES-256-GCM met een ándere sleutel uit dezelfde koppelcode.
- De verbinding is gewoon http binnen het thuisnetwerk/VPN: de inhoud is al versleuteld voordat hij het toestel verlaat.
  Iemand op je netwerk kan dus niets lezen. Wat zo iemand wel zou kunnen: de eerste koppeling voor zijn (als de NAS
  nog niet gekoppeld is) of het synchroniseren verstoren. Je codes op de toestellen raken daar niet door weg.
