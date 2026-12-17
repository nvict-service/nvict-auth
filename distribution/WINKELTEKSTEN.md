# NVict Auth — teksten voor Google Play en de Microsoft Store

Kopieer per veld. Nederlands is de hoofdtaal; Engels (en-US / en-GB) als tweede taal toevoegen.
De stappen in de consoles staan in `msix/STORE_INDIENEN.md`.

- Privacybeleid (NL): https://www.nvict.nl/software/NVict_Auth/privacy.html
- Privacy policy (EN): https://www.nvict.nl/software/NVict_Auth/privacy_en.html
- Website: https://www.nvict.nl/software/NVict_Auth/
- Categorie: Play **Tools**, Store **Beveiliging** (of Hulpprogramma's en tools). Gratis, geen advertenties,
  geen aankopen in de app.

## Nederlands

**Naam:** NVict Auth

**Korte omschrijving** (Play, max. 80 tekens):

    Codes voor tweestapsverificatie, veilig op uw eigen toestel. Zonder account.

**Volledige omschrijving** (Play en Store):

    NVict Auth maakt de codes van zes cijfers waarmee u met tweestapsverificatie (2FA) inlogt bij Microsoft, Google, uw bank, webwinkels en vrijwel elke andere dienst. Uw codes staan versleuteld op uw eigen toestel. Er is geen account nodig en er gaat niets naar ons of naar anderen.

    WAT U ERMEE KUNT
    • Een code toevoegen door de QR-code te scannen, of de sleutel zelf in te voeren
    • Tikken op een code is kopiëren; het klembord wordt daarna vanzelf gewist
    • Groepen met een eigen kleur, zoals Privé, Werk en Familie
    • Per code een logo: een letter, een symbool of een eigen afbeelding
    • Codes vastzetten bovenaan, zoeken, een eigen volgorde en een notitie per code
    • Importeren uit Google Authenticator en uit een bestand met otpauth-regels

    VEILIG
    • De kluis is versleuteld met AES-256
    • Openen met uw vingerafdruk of Windows Hello, met een eigen code als reserve
    • Vergrendelt vanzelf; schermafbeeldingen zijn geblokkeerd
    • Een prullenbak: een verwijderde code is 30 dagen terug te halen
    • Geen advertenties, geen tracking, geen analysediensten

    OP AL UW TOESTELLEN
    • Voor Android en Windows
    • Synchroniseren via een map die u zelf kiest, bijvoorbeeld van OneDrive, Google Drive of Synology Drive. NVict Auth zet daar één versleuteld bestand in dat alleen met uw wachtwoord te lezen is
    • Voor gevorderden: synchroniseren via een eigen server op uw thuisnetwerk

    BACK-UP
    • Een versleutelde back-up met een eigen wachtwoord
    • Automatische back-up naar een map die u één keer kiest

    Let op: er is geen herstel via ons. Zonder uw code en zonder back-up zijn uw codes niet terug te halen. Zet daarom de automatische back-up aan.

    NVict Auth is gemaakt door NVict Service in Sluis.

**Functies** (Store, één per regel):

    Codes voor tweestapsverificatie (TOTP) voor vrijwel elke dienst
    Versleutelde kluis op uw eigen pc (AES-256)
    Openen met Windows Hello
    QR-code van het scherm, het klembord of een afbeelding lezen
    Groepen met kleur, logo per code, vastzetten en zoeken
    Synchroniseren via een eigen map (OneDrive, Google Drive, Synology Drive)
    Automatische versleutelde back-up
    Geen account, geen advertenties, geen tracking

**Zoektermen** (Store, max. 7): 2FA, tweestapsverificatie, authenticator, TOTP, verificatiecode, beveiliging, inloggen

**Wat is er nieuw** (eerste uitgave):

    Eerste uitgave van NVict Auth.

## English

**Name:** NVict Auth

**Short description** (Play, max. 80 characters):

    Two-step verification codes, kept safe on your own device. No account.

**Full description** (Play and Store):

    NVict Auth makes the six-digit codes you use to log in with two-step verification (2FA) at Microsoft, Google, your bank, web shops and nearly every other service. Your codes are stored encrypted on your own device. No account is needed and nothing is sent to us or to anyone else.

    WHAT YOU CAN DO
    • Add a code by scanning the QR code, or by entering the key yourself
    • Tap a code to copy it; the clipboard is cleared automatically afterwards
    • Groups with their own colour, such as Private, Work and Family
    • A logo for each code: a letter, a symbol or your own image
    • Pin codes to the top, search, set your own order and add a note to each code
    • Import from Google Authenticator and from a file with otpauth lines

    SAFE
    • The vault is encrypted with AES-256
    • Open with your fingerprint or Windows Hello, with your own code as a fallback
    • Locks automatically; screenshots are blocked
    • A trash: a deleted code can be restored for 30 days
    • No advertising, no tracking, no analytics

    ON ALL YOUR DEVICES
    • For Android and Windows
    • Sync through a folder you choose yourself, for example from OneDrive, Google Drive or Synology Drive. NVict Auth puts one encrypted file there that can only be read with your password
    • For advanced users: sync through your own server on your home network

    BACKUP
    • An encrypted backup with its own password
    • Automatic backup to a folder you choose once

    Please note: we cannot recover anything for you. Without your code and without a backup your codes cannot be brought back. So turn on the automatic backup.

    NVict Auth is made by NVict Service in Sluis, the Netherlands.

**Features** (Store, one per line):

    Two-step verification codes (TOTP) for nearly every service
    Encrypted vault on your own PC (AES-256)
    Open with Windows Hello
    Read a QR code from the screen, the clipboard or an image
    Groups with colours, a logo per code, pinning and search
    Sync through your own folder (OneDrive, Google Drive, Synology Drive)
    Automatic encrypted backup
    No account, no advertising, no tracking

**Search terms** (Store, max. 7): 2FA, two-factor, authenticator, TOTP, verification code, security, login

**What's new** (first release):

    First release of NVict Auth.

## Schermafbeeldingen

Staan in `distribution/schermafbeeldingen/`, Nederlands (`nl`) en Engels (`en`):

- `android/` — 5 afbeeldingen van 1078×2152 voor Google Play (hoogte hooguit twee keer de breedte, eis van Google) (lijst licht en donker, code bewerken, instellingen,
  vergrendeld);
- `windows/` — 5 afbeeldingen van 1920×1080 voor de Microsoft Store en de website.

Het zijn de echte schermen van de app en het programma, gevuld met een testkluis (verzonnen diensten en accounts) en
getekend op GitHub, zonder telefoon of pc. Daardoor ontbreken de statusbalk van Android en de titelbalk van Windows,
en staat Windows Hello op "niet ingesteld". Opnieuw maken: GitHub › Actions › Schermafbeeldingen › Run workflow
(de tests staan in `app/src/test` en `desktop/src/test`).

## Overige afbeeldingen

- **Functieafbeelding voor Google Play** (1024×500): `distribution/play/functieafbeelding-1024x500.png` (Nederlands).
- **Play-pictogram** 512×512: `desktop/icon.png`.

## Productpagina voor nvict.nl

`distribution/website/`: `nvict-auth.html`, `nvict-auth.css` en twee afbeeldingen in `images/`, gemaakt naar het
voorbeeld van `nvict-sync.html`. Zet ze in de hoofdmap van de website (de afbeeldingen in `images/`); het adres wordt
`https://nvict.nl/nvict-auth`. Nog zelf doen: NVict Auth in het menu Software en op de pagina Software-download
zetten, en de link naar de Store en Google Play in het blauwe vak zodra die er zijn.
