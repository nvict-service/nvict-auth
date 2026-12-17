# NVict Auth in de Microsoft Store en Google Play

Het Windows-programma wordt op de pc gebouwd met `python build.py --no-sign` (via `_nvict_build`, zie
`BOUWEN.md`). Dat levert:

- `Output\NVict_Auth_Setup.exe` — installatieprogramma voor nvict.nl (gaat vanzelf naar de websitemap, met de
  privacyverklaring, de disclaimer en `updates\nvict_auth_version.json`);
- `Output\NVictAuth.msix` — pakket voor de Microsoft Store (niet ondertekend: dat doet de Store).

De Android-app komt van GitHub (release `android-v1.0.N`): `NVictAuth-1.0.N.aab` voor Google Play (ondertekend met
`signing/nvict-auth.jks` = uploadsleutel) en `NVictAuth-1.0.N.apk` voor de eigen telefoon.

## Stand

- Naam **NVict Auth** gereserveerd, Store-ID `9NR7PH0RJLH9` (https://apps.microsoft.com/detail/9NR7PH0RJLH9);
  identiteit `NVictService.NVictAuth` klopt. **Ingediend voor certificering op 17-12-2026** (Submission 1, versie
  1.1.1): gratis, alle markten, categorie Beveiliging, leeftijd 3+, vermelding Nederlands en Engels uit
  `distribution/WINKELTEKSTEN.md` met de vijf Windows-schermafbeeldingen per taal, toelichting bij runFullTrust
  onder Aanvullende testgegevens.
- Het Store-pakket is als testpakket geïnstalleerd en Windows Hello werkt erin (Neil, 13-12-2026). Zelf testen:
  `msix\Testpakket maken.bat` na een build; daarna `Output\storetest\Installeren.bat`.
- De koppeling met IDP lite werkt in de Store-versie niet (de gegevensmap van een Store-app is afgeschermd); wie
  IDP lite gebruikt neemt de versie van nvict.nl.
- De Store-versie zoekt niet zelf naar updates (`Updates.packaged`).
- Teksten voor beide winkels: `distribution/WINKELTEKSTEN.md`.

## Microsoft Store

1. https://partner.microsoft.com/dashboard → Apps en games → Nieuw product → MSIX- of PWA-app → naam **NVict Auth**.
2. Productbeheer → Productidentiteit: vergelijk `Package/Identity/Name` en `Publisher` met
   `msix_identity_name` en `msix_publisher` in `app_meta.yaml`. Wijkt er iets af: aanpassen, opnieuw bouwen.
3. Privacybeleid: https://www.nvict.nl/software/NVict_Auth/privacy.html (moet eerst online staan).
4. Prijs gratis, categorie Beveiliging, leeftijd 3+. Beperkte mogelijkheid: alleen `runFullTrust`. Toelichting
   (Engels, max. 500 tekens):

   > Desktop (Win32, Kotlin/Compose) authenticator for two-factor codes (TOTP) by NVict Service, Sluis (NL). Needs
   > runFullTrust to keep its encrypted vault, write backups to a folder the user selects and unlock with Windows
   > Hello. No elevation, no drivers, no services, no account. Test: choose a vault code of 10+ characters, then add
   > a code by hand. Privacy: https://www.nvict.nl/software/NVict_Auth/privacy.html

## Google Play

1. Play Console → App maken → **NVict Auth**, gratis, app.
2. Play App Signing aanzetten; de sleutel in `signing/` wordt de uploadsleutel.
3. Privacybeleid: zelfde adres als hierboven.
4. Gegevensveiligheid: er worden geen gegevens verzameld of gedeeld. Rechten: camera (QR-code scannen),
   vingerafdruk, internet (alleen voor een eigen server op het eigen netwerk; daarom ook onversleuteld verkeer
   toegestaan: de inhoud is zelf al versleuteld en adressen buiten het eigen netwerk worden geweigerd).
5. Eerst een interne test met de `.aab`, daarna productie.
