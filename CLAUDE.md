# NVict Auth — overdracht voor een nieuwe sessie

Eigen 2FA-app van Neil Verschoore (NVict Service), ter vervanging van Authy: tijdcodes (TOTP) met groepen, een logo per
code, tikken = kopiëren, versleutelde kluis, openen met de vingerafdruk (code als reserve) en een versleutelde back-up.
Gestart 06-12-2026.

> **Werkwijze met Neil** (zelfde als `nvict-planning`): communicatie in het Nederlands; code in één keer definitief.
> Release-link altijd als `https://github.com/nvict-service/nvict-auth/releases/tag/v1.0.N` (geen directe downloadlink).
> Commits, release-notes en bestanden **zonder enige verwijzing naar Claude of de chatsessie**. Commit-auteur = Neil:
> `git config user.name "Neil Verschoore"` en `git config user.email "250683547+nvict-service@users.noreply.github.com"`.
> Eerlijk melden wat niet op een toestel getest is.

## Repo en build

- Repo `nvict-service/nvict-auth` (privé), branch `main`. Elke push naar `main` bouwt via GitHub Actions
  (`.github/workflows/build.yml`): `:core:test :app:assembleRelease` → `NVictAuth-1.0.N.apk` in release `v1.0.<run_number>`;
  alleen de nieuwste release blijft staan. Commit zonder build: `[skip ci]` in het commitbericht.
- Compilefouten: bij een mislukte build staan de foutregels als commit-comment
  (`gh api repos/nvict-service/nvict-auth/commits/<sha>/comments --jq '.[].body'`).
- Lokaal bouwen kan niet in de sandbox (geen Maven/Android SDK). `:core` is wél lokaal te compileren en te testen met de
  Kotlin-compiler die bij Gradle zit (`/opt/gradle/lib`: kotlin-compiler-embeddable, kotlinx-serialization-json, junit).
- Ondertekensleutel `signing/nvict-auth.jks` (alias `nvict-auth`), wachtwoord in de workflow, zoals bij de andere apps.
  Daarom moet de repo privé blijven.

## Techniek

- Kotlin 2.1.0, AGP 8.7.3, JDK 17, compileSdk 35, **minSdk 30** (sleutel die alleen met biometrie te gebruiken is).
- `:core` (puur Kotlin/JVM, bedoeld om straks ook door het Windows-programma gebruikt te worden):
  - `Totp.kt`: `Base32`, `Algorithm`, `Totp` (RFC 4226/6238).
  - `Vault.kt`: `Entry`, `Group`, `Vault` (opslaan, verwijderen als lege regel, groepen, zoeken, `addAll` zonder dubbelen,
    `merge` = per code/groep wint de laatste wijziging), `VaultJson`.
  - `VaultCrypto.kt`: AES-256-GCM + PBKDF2-HMAC-SHA256 (600.000 rondes); `VaultFile` (kluisbestand: inhoud versleuteld met
    een willekeurige kluissleutel, die verpakt is met de sleutel uit de code en — als de vingerafdruk aan staat — met een
    sleutel uit de Android Keystore); `Backup` (los bestand `.nvauth` met eigen wachtwoord).
  - `OtpAuth.kt`: `otpauth://totp/…` lezen/schrijven en de exportcodes van Google Authenticator (`otpauth-migration://`).
  - Tests: `CoreTest` (testwaarden uit de RFC's, versleuteling heen en terug, verkeerde code, samenvoegen).
- `:app` (Android, Compose, Material 3, kleuren `ui/Theme.kt` = huisstijl van de NVict-apps):
  - `AuthViewModel`: toestanden SETUP / LOCKED / OPEN; alles wat het kluisbestand wijzigt loopt in volgorde over één
    schrijfthread; de kluissleutel staat alleen in het geheugen zolang de app open is.
  - `BioKey`: Keystore-sleutel (AES-GCM, alleen na sterke biometrie, vervalt als de vingerafdrukken wijzigen → dan één keer
    de code en opnieuw aanzetten).
  - `MainActivity`: `FLAG_SECURE`, vergrendelen bij sluiten (instelbaar: meteen / 1 min / 5 min), BiometricPrompt met
    CryptoObject, QR-scanner van Google Play-services (geen camerarecht), klembord (gemarkeerd als gevoelig, gewist na 30 s).
  - Schermen in `ui/`: `LockScreens`, `ListScreen` (tabbladen per groep, zoeken, tikken = kopiëren, lang drukken =
    bewerken/verwijderen), `EditScreen`, `GroupsScreen`, `SettingsScreen`.
- **Geen INTERNET-recht** in fase 1. `allowBackup=false`: de kluis gaat niet mee in de Android-back-up.
- Logo per code: beginletter (standaard), symbool (`e:<emoji>`) of eigen afbeelding (`i:<base64 webp 96 px>`), in de kluis.

## Plan

1. **Fase 1 (deze versie):** Android-app zoals hierboven.
2. **Fase 2:** synchroniseren via de NAS, alleen bereikbaar op het thuisnetwerk of via VPN (niet via de reverse proxy);
   de NAS bewaart alleen de versleutelde kluis; samenvoegen met `Vault.merge`. Los Windows-programma (Compose Desktop op
   `:core`), te openen met Windows Hello. Dan komt er wel netwerktoegang in de app (alleen het lokale adres).
3. Passkeys: bewust niet (besluit Neil 06-12-2026).

## Overzetten uit Authy

Authy kan niet exporteren. Per account bij de dienst de tweestapsverificatie opnieuw instellen en de nieuwe QR-code
in NVict Auth scannen; Authy pas weghalen als alles getest is.
