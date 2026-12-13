# NVict Auth in de Microsoft Store en Google Play

Elke build op GitHub zet in de release:

- `NVictAuth-1.0.N.msix` — pakket voor de Microsoft Store (niet ondertekend: dat doet de Store);
- `NVictAuth-1.0.N.aab` — bundel voor Google Play (ondertekend met `signing/nvict-auth.jks` = uploadsleutel);
- `NVictAuth-website-1.0.N.zip` — alles voor nvict.nl: uitpakken in de map `software` van de website
  (`NVict_Auth\NVictAuth-setup.msi`, `privacy.html`, `disclaimer.html` en `updates\nvict_auth_version.json`).

## Stand

- Naam **NVict Auth** nog niet gereserveerd in Partner Center en nog geen app in de Play Console.
- `identity_name` in `msix/identity.properties` is een **gok** (`NVictService.NVictAuth`); de uitgever is hetzelfde
  account als de andere NVict-programma's.
- Het MSIX-pakket is nog nooit geïnstalleerd of getest. Onzeker: of Windows Hello (loopt via Windows PowerShell)
  binnen een Store-pakket werkt. De koppeling met IDP lite werkt in de Store-versie niet (de gegevensmap van een
  Store-app is afgeschermd); wie IDP lite gebruikt neemt de versie van nvict.nl.
- De Store-versie zoekt niet zelf naar updates (`Updates.packaged`).

## Microsoft Store

1. https://partner.microsoft.com/dashboard → Apps en games → Nieuw product → MSIX- of PWA-app → naam **NVict Auth**.
2. Productbeheer → Productidentiteit: vergelijk `Package/Identity/Name` en `Publisher` met
   `msix/identity.properties`. Wijkt er iets af: aanpassen, opnieuw bouwen.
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
