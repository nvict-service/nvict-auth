# NVict Auth — overdracht voor een nieuwe sessie

Eigen 2FA-app van Neil Verschoore (NVict Service), ter vervanging van Authy: tijdcodes (TOTP) met groepen, een logo per
code, tikken = kopiëren, versleutelde kluis, openen met de vingerafdruk (code als reserve), een versleutelde back-up en
synchroniseren via de eigen NAS (alleen thuisnetwerk/VPN). Android-app en Windows-programma. Gestart 06-12-2026.

> **Werkwijze met Neil** (zelfde als `nvict-planning`): communicatie in het Nederlands; code in één keer definitief.
> Release-link altijd als `https://github.com/nvict-service/nvict-auth/releases/tag/v1.0.N` (geen directe downloadlink).
> Commits, release-notes en bestanden **zonder enige verwijzing naar Claude of de chatsessie**. Commit-auteur = Neil:
> `git config user.name "Neil Verschoore"` en `git config user.email "250683547+nvict-service@users.noreply.github.com"`.
> Eerlijk melden wat niet op een toestel getest is.

## Repo en build

- Repo `nvict-service/nvict-auth` (privé), branch `main`. Elke push naar `main` bouwt via GitHub Actions
  (`.github/workflows/build.yml`): `:core:test :app:assembleRelease` → `NVictAuth-1.0.N.apk` en `NVictAuth-NAS-1.0.N.zip`
  (de map `nas/`) in release `v1.0.<run_number>`; de tests draaien tegen de echte `nas/server.py` (`NVA_SYNC_TEST_URL`);
  alleen de nieuwste release blijft staan. Commit zonder build: `[skip ci]` in het commitbericht.
  De job `android` compileert ook `:desktop:compileKotlin` (snelle foutmelding); de job `windows` (windows-latest, na
  `android`) bouwt `:desktop:packageMsi` → `NVictAuth-1.0.N-setup.msi` in dezelfde release.
- Compilefouten: bij een mislukte build staan de foutregels als commit-comment
  (`gh api repos/nvict-service/nvict-auth/commits/<sha>/comments --jq '.[].body'`).
- Lokaal bouwen kan niet in de sandbox (geen Maven/Android SDK). `:core` is wél lokaal te compileren en te testen met de
  Kotlin-compiler die bij Gradle zit (`/opt/gradle/lib`: kotlin-compiler-embeddable, kotlinx-serialization-json, junit).
- Ondertekensleutel `signing/nvict-auth.jks` (alias `nvict-auth`), wachtwoord in de workflow, zoals bij de andere apps.
  Daarom moet de repo privé blijven.

## Techniek

- Kotlin 2.1.0, AGP 8.9.1, JDK 17, compileSdk en targetSdk 36 (eis van Google Play voor nieuwe apps, 17-12-2026; niet op een toestel getest), **minSdk 30** (sleutel die alleen met biometrie te gebruiken is).
- `:core` (puur Kotlin/JVM, bedoeld om straks ook door het Windows-programma gebruikt te worden):
  - `Totp.kt`: `Base32`, `Algorithm`, `Totp` (RFC 4226/6238).
  - `Vault.kt`: `Entry`, `Group`, `Vault` (opslaan, verwijderen als lege regel, groepen, zoeken, `addAll` zonder dubbelen,
    `merge` = per code/groep wint de laatste wijziging), `VaultJson`.
  - `VaultCrypto.kt`: AES-256-GCM + PBKDF2-HMAC-SHA256 (600.000 rondes); `VaultFile` (kluisbestand: inhoud versleuteld met
    een willekeurige kluissleutel, die verpakt is met de sleutel uit de code en — als de vingerafdruk aan staat — met een
    sleutel uit de Android Keystore); `Backup` (los bestand `.nvauth` met eigen wachtwoord).
  - `OtpAuth.kt`: `otpauth://totp/…` lezen/schrijven en de exportcodes van Google Authenticator (`otpauth-migration://`).
  - `Sync.kt`: `SyncKeys` (koppelcode van 20 tekens → `auth`- en `enc`-sleutel via HMAC met twee labels), `SyncSettings`
    (adres + koppelcode; staat versleuteld in het kluisbestand: `VaultFile.settings`), `LocalAddress` (alleen lokale en
    VPN-adressen, al het andere wordt niet benaderd), `SyncTransport`/`HttpTransport`, `SyncClient` (`pair`, `check`,
    `sync` = ophalen → `Vault.merge` → terugsturen als de NAS iets mist; 409 = opnieuw).
  - Tests: `CoreTest` (testwaarden uit de RFC's, versleuteling heen en terug, verkeerde code, samenvoegen) en `SyncTest`
    (nagebootste NAS, twee toestellen, conflict, fouten; `realServer` tegen `nas/server.py` als `NVA_SYNC_TEST_URL` gezet is).
- `:app` (Android, Compose, Material 3, kleuren `ui/Theme.kt` = huisstijl van de NVict-apps):
  - `AuthViewModel`: toestanden SETUP / LOCKED / OPEN; alles wat het kluisbestand wijzigt loopt in volgorde over één
    schrijfthread; de kluissleutel staat alleen in het geheugen zolang de app open is.
  - `BioKey`: Keystore-sleutel (AES-GCM, alleen na sterke biometrie, vervalt als de vingerafdrukken wijzigen → dan één keer
    de code en opnieuw aanzetten).
  - `MainActivity`: `FLAG_SECURE`, vergrendelen bij sluiten (instelbaar: meteen / 1 min / 5 min), BiometricPrompt met
    CryptoObject, eigen QR-scanner met ZXing (`zxing-android-embedded`, camerarecht; bewust geen Google Play-services,
    wens Neil 06-12-2026), klembord (gemarkeerd als gevoelig, gewist na 30 s).
  - Synchroniseren (`AuthViewModel.syncConnect/syncNow/syncDisconnect`, privé `sync`): bij het openen, 3 s na een
    wijziging, elke 2 minuten zolang de app open is en handmatig. Niet bereikbaar = geen fout. Het resultaat wordt
    samengevoegd met wat er intussen lokaal gewijzigd is. UI: Instellingen › Synchroniseren met de NAS.
  - Veel codes overzetten: na een scan de knop "Opslaan en volgende scannen"; de laatst gekozen groep staat alvast ingevuld.
  - Schermen in `ui/`: `LockScreens`, `ListScreen` (tabbladen per groep, zoeken, tikken = kopiëren, lang drukken =
    bewerken/verwijderen), `EditScreen`, `GroupsScreen`, `SettingsScreen`.
- INTERNET-recht alleen voor de NAS (`usesCleartextTraffic`, want http op het thuisnetwerk; de inhoud is al versleuteld
  en `LocalAddress` weigert elk niet-lokaal adres). `allowBackup=false`: de kluis gaat niet mee in de Android-back-up.
- `nas/`: `server.py` (alleen de standaardbibliotheek van Python; `GET /health`, `POST /setup` eerste koppeling,
  ondertekend: `GET /status`, `GET /vault`, `PUT /vault` met `base` = verwachte versie, anders 409; bewaart
  `data/auth.key`, `data/vault.json`, `data/history/` laatste 30; weigert adressen buiten `ALLOW`), `docker-compose.yml`
  (host-netwerk, poort 8477), `LEESMIJ.md` (installatie in Container Manager). Handtekening: HMAC-SHA256 over
  `methode\npad\ntijd\nsha256(body)` in `X-NVA-Sign`, tijd in `X-NVA-Time` (max. 5 min verschil).
- Logo per code: beginletter (standaard), symbool (`e:<emoji>`) of eigen afbeelding (`i:<base64 webp 96 px>`), in de kluis.

## Uitbreidingen v1.0.3 (06-12-2026, keuze Neil uit een lijst; alles behalve "codes verborgen tot je tikt")

- **Kern:** `Entry.favorite/sort/note/trashedAt`, `Group.color` (ARGB als Long); `VaultJson.VERSION` = 2 (versie 1 blijft
  leesbaar). `Vault.ordered(list, custom)` (vastgezet eerst, dan naam of eigen volgorde), `trash/restore/purge`
  (`TRASH_DAYS` = 30, opruimen bij het openen), `setFavorite`, `moveToGroup`, `reorder(ids)` (de codes van een tabblad
  wisselen onderling van plek; de rest blijft staan). `SyncResult.clockOffsetMs` uit de `Date`-kop van het antwoord van de
  NAS (dus geen wijziging aan `server.py`). Tests `VaultFeaturesTest` (in `SyncTest.kt`).
- **Lijst (`ui/ListScreen.kt`, `ListActions`):** vegen naar links = bewerken, naar rechts = naar groep
  (`SwipeToDismissBox`, schuift altijd terug); lang drukken = menu (bewerken, vastzetten, naar groep, notitie, QR-code
  tonen, selecteren, verwijderen = prullenbak); selecteren (`Mode.SELECT`: alles, naar groep, vastzetten, verwijderen);
  volgorde wijzigen (`Mode.REORDER`, `ReorderList`: greepje of pijltjes, zonder automatisch scrollen); menu Op naam /
  Eigen volgorde (`sort_custom`, per toestel); volgende code in de laatste 5 seconden; streep en tabblad in de
  groepskleur; meldingen boven de lijst (klok wijkt ≥ 30 s af van de NAS; codes die nog niet in een back-upbestand staan,
  `backed_up_ids` in de instellingen van het toestel). Het open tabblad wordt in `OpenRoot` bewaard.
- **Overig:** `ui/TrashScreen.kt`; kleur per groep in `GroupsScreen` (`GROUP_COLORS`); notitie en vastzetten in
  `EditScreen`; `Qr.kt` (QR-code tonen van een code, QR-code uit een afbeelding lezen, ZXing); kluis wissen na
  `WIPE_AFTER_CODES` (10) foute codes (`wipe_after`/`failed_codes`; alleen aan te zetten met NAS-sync; `AuthViewModel.wipe`).
- **Niet op een toestel getest bij oplevering:** vegen, slepen, selecteren, QR uit afbeelding, wissen na foute codes.
- **v1.0.4:** Neil meldde "verschuiven van de codes gaat niet" (v1.0.3: per regel een eigen `detectDragGestures` op het
  greepje; oorzaak niet vastgesteld). `ReorderList` opnieuw gemaakt: één aanraakgebied voor de hele lijst
  (`awaitEachGesture`: op het greepje meteen slepen, elders na vasthouden), plek uit de vingerpositie, meeschuiven bij de
  rand, uitleg bovenaan, "Volgorde wijzigen" ook in het menu bij lang drukken. Nog niet door Neil bevestigd.

## Windows-programma (v1.0.6, 06-12-2026; `:desktop`, Compose Desktop 1.7.3 op `:core`)

- Eigen schermen voor Windows (niet de Android-schermen): `desktop/src/main/kotlin/nl/nvict/auth/desktop/`.
  Gegevens in `%APPDATA%\NVict Auth` (`vault.json`, `settings.properties`, `log.txt`, `link.token`, `app.path`).
  MSI per gebruiker, eigen `upgradeUuid`, pictogram `desktop/icon.ico` (zie "Pictogram" onderaan).
- `AuthModel` = de Windows-versie van `AuthViewModel` (zelfde regels: schrijfthread, sync bij openen / 3 s na een
  wijziging / elke 2 min, prullenbak, back-up, wissen na 10 foute codes). De kluis op de pc is een eigen kluisbestand
  met een eigen code; de inhoud komt via de NAS (zelfde koppelcode als de telefoon).
- **Windows Hello** (`Hello.kt`): Windows maakt een sleutel "NVict Auth" (KeyCredentialManager) die alleen na Windows Hello
  te gebruiken is; een vast willekeurig getal (`VaultFile.bioIv`) wordt ondertekend, SHA-256 van de handtekening is de
  sleutel waarmee de kluissleutel verpakt is, daaroverheen DPAPI van het Windows-account (`VaultFile.byBio`). De aanroep
  loopt via Windows PowerShell 5.1 (`-EncodedCommand`, zonder venster); het venster van Windows Hello wordt naar voren
  gehaald (`Credential Dialog Xaml Host`). Aanzetten vraagt twee keer om Hello (sleutel maken + ondertekenen). Bij het
  starten wordt meteen om Hello gevraagd, na vergrendelen niet (knop). Sleutel weg of ander account → Hello uit, code nodig.
  **v1.0.8 (07-12-2026):** eerste test Neil gaf bij aanzetten "Cannot convert argument data … System.__ComObject … to
  Windows.Storage.Streams.IBuffer" (PowerShell geeft een buffer van `CryptographicBuffer` niet door). Nu gaat het getal
  als .NET-buffer (`WindowsRuntimeBufferExtensions.AsBuffer`) en komt de handtekening via `ToArray` (reflectie) terug.
  Sleutel maken en openen werkten in die test dus al; ondertekenen is nog niet bevestigd.
- Vergrendelen: zonder activiteit (1/5/15/60 min of niet; `lock_minutes`), bij minimaliseren (`lock_minimize`), knop.
  Venster verborgen voor schermopnames (`SetWindowDisplayAffinity`, instelbaar: `hide_capture`), donkere titelbalk (DWM).
- Scherm (`ui/MainScreen.kt`): links groepen (kleur, aantal), prullenbak, groepen beheren; midden kaarten in een raster
  (klik = kopiëren, laatste 5 s rood + volgende code, ⋮ of rechtsklik = menu: bewerken, vastzetten, naar groep, klant,
  QR-code tonen, omhoog/omlaag, verwijderen); boven zoeken, Op naam / Eigen volgorde, + Toevoegen (QR van het scherm:
  venster minimaliseert en alle schermen worden afgezocht; QR van het klembord; QR uit een afbeelding; otpauth-link
  plakken; handmatig; importeren), synchroniseren, instellingen, vergrendelen. `ui/Dialogs.kt`: code bewerken (logo:
  letter / symbool / afbeelding als `i:<base64 png>`), groepen, klant kiezen, instellingen.
- **Niet in het Windows-programma:** meerdere codes selecteren, slepen (volgorde gaat met Omhoog/Omlaag), camera.
  Een gekopieerde code komt in de klembordgeschiedenis van Windows (Win+V) als die aan staat; alleen het klembord zelf
  wordt na 30 s gewist.
- **Koppeling met IDP lite op Windows** (`IdpLink.kt`, alles op 127.0.0.1): NVict Auth luistert op poort **47831**
  (`POST /show` = venster tonen; `POST /client` met kop `X-NVA-Token` = inhoud van `%APPDATA%\NVict Auth\link.token` en
  JSON `{"id","name"}` = codes van die klant tonen). Starten met `--client-id=… --client-name=…` doet hetzelfde (een
  tweede start geeft het door aan de eerste); `app.path` = pad van het programma, zodat IDP lite het kan starten.
  Klant kiezen: `GET http://127.0.0.1:47821/clients` bij IDP lite met kop `X-IDP-Token` = inhoud van
  `%APPDATA%\IDP lite\nvictauth.token`, antwoord `{"ok":true,"clients":[{"id","name","city"}]}`. Er gaan nooit codes
  of sleutels naar IDP lite. IDP lite-kant: repo `nvict-planning`, wens 90.

## Koppeling met IDP lite (v1.0.5, 06-12-2026; keuze Neil: klantkiezer van IDP lite + knop in IDP lite, later ook Windows)

- Doel: bij een code zien van welke klant hij is. `Entry.clientId` (Klant-id = debiteur-/crediteurnummer uit IDP lite) en
  `clientName`; `VaultJson.VERSION` = 3. `Vault.forClient`, `setClient`; zoeken vindt ook op klantnaam en Klant-id.
- `IdpLink.kt`: NVict Auth start `nl.nvict.idplite.action.PICK_CLIENT` (pakket `nl.nvict.idplite`) en krijgt `client_id` +
  `client_name` terug (bewerkscherm › Klant, en "Klant" bij meerdere geselecteerde codes). IDP lite start
  `nl.nvict.auth.action.SHOW_CLIENT` met dezelfde extra's: `MainActivity.handleIntent` → `AuthViewModel.showClient` →
  `UiState.clientFilter`; na het openen van de kluis toont de lijst alleen de codes van die klant ("Alle codes" sluit het);
  een nieuwe code krijgt die klant alvast.
- **Er gaan nooit codes of sleutels naar IDP lite**; de koppeling staat alleen in de (versleutelde) kluis.
- IDP lite-kant: repo `nvict-planning`, wens 89 (`nvictauth/`). Windows: zie "Windows-programma" hierboven.
- **v1.0.7 (06-12-2026, wens Neil: de knop 2FA-codes in IDP lite alleen als er codes voor die klant zijn):** buiten de
  kluis staat een lijst met **alleen de Klant-id's** waar minstens één code bij hoort (`Vault.clientIds`; geen namen,
  codes of sleutels; door Neil akkoord bevonden). Bijgewerkt bij openen, elke wijziging en na synchroniseren
  (`publishClients`), gewist bij het wissen van de kluis. Android: `ClientIndex` (eigen instellingenbestand) +
  `ClientIdsProvider` (`content://nl.nvict.auth.clients/ids`, kolom `client_id`; alleen voor pakket `nl.nvict.idplite`
  met het certificaat van IDP lite, anders een lege lijst). Windows: `%APPDATA%\NVict Auth\clients.txt` (één id per
  regel). De lijst is zo actueel als de laatste keer dat de kluis op dat toestel open was. IDP lite-kant: wens 91.

## Automatische back-up (v1.0.9, 07-12-2026; keuzes Neil: gekozen map, na elke wijziging, laatste 10, Android en Windows)

- Eén keer instellen (Instellingen › Back-up): map kiezen + wachtwoord (min. 8 tekens). Daarna schrijft de app 10 s na een
  wijziging (ook na synchroniseren, en bij het openen als de vorige poging mislukte) zelf een back-upbestand; staat er bij
  het vergrendelen nog een te wachten, dan meteen. **Eén bestand per dag** (`NVict-Auth-auto-jjjj-mm-dd.nvauth`, een latere
  wijziging op dezelfde dag vervangt het), de laatste 10 blijven staan; gewone back-upbestanden in dezelfde map blijven
  ongemoeid. Een lege kluis overschrijft niets.
- `:core` `AutoBackup` (`Settings(folder, password)`, `fileName`, `toDelete`, `signature` = SHA-256 van de kluisinhoud;
  gelijk aan de vorige back-up = niets doen). Map en wachtwoord staan versleuteld in het kluisbestand bij de andere
  instellingen van het toestel: `VaultFile.autoBackup/withAutoBackup` (delen het blok `settings` met de NAS-koppeling;
  het een laat het ander staan). Tests in `SyncTest.kt` (`deviceSettingsKeepEachOther`, `autoBackupKeepsTheLastTen`).
- Android: `BackupFolder` (mappenkiezer van Android, blijvende toestemming voor alleen die map; `DocumentsContract`),
  `AuthViewModel.autoBackupEnable/Disable/Now`, `runBackup`; `Host.pickBackupFolder`. Windows: gewone map
  (`JFileChooser`), `AuthModel` idem. Stand en laatste tijd in Instellingen; na een geslaagde back-up telt de melding
  "codes nog niet in een back-up" ze als bewaard. Instellingen `auto_backup_signature` / `auto_backup_at` per toestel.
- **Niet op een toestel getest.** Onzeker: of mappen van cloud-apps (OneDrive, Synology Drive) zich op Android als map
  laten kiezen en overschrijven; een gewone map op de telefoon werkt naar verwachting wel.

## Uiterlijk zoals NVict Pass (v1.0.10, 12-12-2026; wens Neil: uiterlijk gelijk trekken, thema en kleuren instelbaar, menu's met pictogrammen)

- De oude huisstijl (donkerblauw `#0F0F18` met cyaan) is vervangen door die van NVict Pass: licht `#F3F3F3` / donker
  `#1E1E1E` / echt zwart, accent standaard blauw `#10A2DD`. Het pictogram van de app heeft eigen kleuren (zie "Pictogram" onderaan).
- `:core` `Appearance` (thema system/light/dark/black, accent blue/purple/green/orange/red/graphite, Android ook
  `dynamic` = kleuren van de achtergrond vanaf Android 12; tekstgrootte small/normal/large/xlarge) met dezelfde
  kleurwaarden als `nvict-pass` (`ui/Theme.kt` / `ui/theme.py`). Per toestel, niet in de kluis.
- **`NVictColors` is nu veranderlijk** (Android `ui/Theme.kt`, Windows `ui/Common.kt`): elke kleur is een
  `mutableStateOf` die `NVictTheme` vult uit het gekozen kleurenschema (`setFrom`). De namen zijn gebleven (`Cyan` =
  accentkleur, `Header` = kopbalk/zijbalk), dus schermen gebruiken ze zoals voorheen. **Geen vaste kleuren meer in de
  schermen zetten** (geen `Color.White` voor tekst: gebruik `NVictColors.Title`/`Text`; vlakjes `Field`/`Surface`,
  lijnen `Line`), anders is het in het lichte thema onleesbaar. Wit mag alleen op een gekleurd vlak.
- Android: `Look` (voorkeuren `nvict_auth_look`: `look_theme`/`look_accent`/`look_text`), `ui/AppearanceSettings.kt`
  (Instellingen › Uiterlijk, bovenaan), statusbalk en navigatiebalk volgen het thema, startkleuren in
  `values`/`values-night`. Menu's (⋮ en lang drukken op een code) hebben pictogrammen; daarvoor is
  `material-icons-extended` toegevoegd (de APK wordt daardoor groter; er is geen R8).
- Windows: `AuthModel.setLook` (`look_*` in `settings.properties`), Instellingen › Uiterlijk, titelbalk van Windows in
  de themakleur (`WinWindow.titleBar`). Geen "kleuren van de achtergrond" op Windows.
- **Niet op een toestel of pc getest**; vooral het lichte thema is nieuw voor elk scherm.

## Instellingen en controle (13-12-2026, wens Neil: zelfde als bij NVict Pass)

- Uitleg staat nooit direct in Instellingen maar achter een i-symbool: `InfoButton` en `SectionTitle(tekst, uitleg)`
  (Android `ui/Components.kt`, Windows `ui/Common.kt`; Windows `SettingRow(titel, info =, status =)`). Wat wel in beeld
  blijft is de stand (laatste synchronisatie, aantal codes zonder back-up, map van de automatische back-up).
- Volgorde: Beveiliging (met klembord) › Synchroniseren › Back-up › Uiterlijk › Over.
- Twaalf accentkleuren in `core/Appearance.ACCENTS` (zelfde als NVict Pass); `Accent.darkTextOnDark` bepaalt de tekstkleur
  op een accentvlak in een donker thema.
- Beveiliging nagelopen: versleuteling, vergrendelen (echte klok), klembord, NAS-server, koppeling met IDP lite en de
  lijst met Klant-id's waren in orde. Aangescherpt: `/show` op de pc weigert verzoeken met een `Origin`-kop (webpagina's);
  `nas/server.py` zet `auth.key` op 600 en weigert een handtekening die geen 64 hex-tekens is.
- **Sterkere code op de pc (v1.0.12, keuze Neil 13-12-2026):** `desktop/CodeRule.kt`: minstens 10 tekens, niet alleen
  cijfers, minstens 4 verschillende tekens. Reden: het kluisbestand staat in `%APPDATA%\NVict Auth\vault.json`; wie dat
  bestand heeft kan een korte cijfercode in minuten raden. Geldt bij een nieuwe kluis en bij Code wijzigen (ook in
  `AuthModel` zelf). Bestaande kluis: `code_checked` in `settings.properties` wordt true zodra vaststaat dat de code
  voldoet (openen met de code, of wijzigen). Zolang dat niet zo is, vraagt het programma bij elk openen om de code te
  wijzigen (`UiState.weakCode`, venster in `MainScreen`). Bewust met een knop "Later": wie alleen Windows Hello gebruikt
  en zijn code kwijt is, mag niet buitengesloten worden van zijn 2FA-codes. Op Android blijft het minimum 6 tekens
  (andere apps kunnen daar niet bij het kluisbestand).

## Publieke uitgave, stap 1 (13-12-2026; besluit Neil: één app, zijn eigen onderdelen blijven vanzelf verborgen)

Doel: NVict Auth ook op nvict.nl, Google Play en de Microsoft Store, bruikbaar zonder NAS en zonder IDP lite.

- **Synchroniseren via een map** (`core/FolderSync.kt`): alle toestellen delen één versleuteld bestand
  `NVict-Auth-sync.nvauth` in een map die de gebruiker kiest (OneDrive, Google Drive, Synology Drive…). Het bestand is
  een gewone back-up (`Backup.export`, eigen wachtwoord, min. 8 tekens) en dus ook terug te zetten. `FolderSync.Client`
  leest, voegt samen (`Vault.merge`) en schrijft alleen als het bestand iets mist; een ongewijzigd bestand wordt niet
  opnieuw ontsleuteld. Verkeerd wachtwoord = `WrongCodeException`, het bestand blijft ongemoeid. Map + wachtwoord staan
  versleuteld in het kluisbestand (`VaultFile.folderSync/withFolderSync`, sleutels `syncFolder`/`syncPassword`).
  Android: `BackupFolder.store/read` (mappenkiezer, dezelfde als de automatische back-up); Windows: `FileFolder`.
  Tests `folderSyncBetweenTwoDevices`, `folderSyncRefusesAnotherPassword` (`SyncTest.kt`).
- **Eén van de twee:** map óf eigen server; instellen van de een zet de ander uit. `sync()` in `AuthViewModel`/`AuthModel`
  doet beide (zelfde momenten: openen, 3 s na een wijziging, elke 2 min, handmatig); `SyncUi.folder` niet leeg = via een
  map. "Kluis wissen na foute codes" kan bij beide (`sync.configured`).
- **Instellingen › Synchroniseren:** "Via een map" voor iedereen, "Eigen server (geavanceerd)" = de NAS-server. In
  teksten die elke gebruiker ziet staat geen "NAS" meer (alleen in de uitleg bij Eigen server).
- **IDP lite alleen als het er is:** Android `IdpLink.installed` → `Host.idpLite`; zonder IDP lite geen kaart Klant in
  het bewerkscherm en geen knop Klant bij selecteren (`onPickClient`/`ListActions.client` zijn dan null). Windows
  `AppDir.hasIdpLite` (map `%APPDATA%\IDP lite` bestaat): anders geen Klant in het bewerkvenster, het menu en het zoekveld.
  Een code die al een klant heeft blijft die tonen.
- **Niet op een toestel of pc getest.** Onzeker op Android: of de map van een cloud-app (OneDrive, Google Drive) zich als
  map laat kiezen en een bestaand bestand laat overschrijven, en hoe snel die app het bestand zelf doorzet. Schrijven
  twee toestellen tegelijk, dan maakt de cloud-app soms een kopie met een andere naam; die wordt niet gelezen (de
  wijziging staat nog in de kluis van dat toestel en gaat bij de volgende ronde alsnog mee).

## Publieke uitgave, stap 2 (13-12-2026)

- **Windows Hello werkt** (bevestigd door Neil 13-12-2026, versie van nvict/GitHub, MSI).
- **Teksten:** `legal/privacy.txt` en `legal/disclaimer.txt` (UTF-8 met BOM, u-vorm) → `python web/make_pages.py` →
  `web/privacy.html`, `web/disclaimer.html` (opnieuw draaien na een wijziging en meecommitten). Adres:
  `https://www.nvict.nl/software/NVict_Auth/`. Instellingen › Over linkt ernaar (Android `LEGAL_URL` via de browser,
  Windows `Updates.PRIVACY_URL/DISCLAIMER_URL`). **Wijzigt er iets aan wat de app met gegevens doet, pas dan de
  privacyverklaring aan.**
- **Nieuwe versie zoeken (alleen Windows, websiteversie):** `core/VersionCheck` (`newer`, `trusted` = alleen https van
  nvict.nl, `parse` eist een controlesom; test `versionCheckOnlyTrustsTheOwnWebsite`), `desktop/Updates.kt`
  (`CHECK_URL` = `https://www.nvict.nl/software/updates/nvict_auth_version.json`, `download` controleert sha256,
  `install` = msiexec, daarna sluit het programma; `packaged` = draait als Store-app → niets zoeken).
  `AuthModel.checkUpdates(manual)` bij het starten, hooguit eens per 20 uur; uit te zetten (`check_updates`).
  Melding boven de lijst + Instellingen › Over. Runtime-module `jdk.crypto.ec` erbij voor https.
- **Build:** release bevat nu ook `NVictAuth-1.0.N.aab` (Google Play), `NVictAuth-1.0.N.msix` (Store, stap mag
  mislukken; de reden staat dan als commit-comment) en `NVictAuth-website-1.0.N.zip` (uitpakken in `software` van de
  website; Neil zet het zelf online). MSIX: `msix/build.ps1` (makepri + makeappx op de map van
  `:desktop:createDistributable`), `msix/AppxManifest.xml`, `msix/identity.properties` (naam is een gok),
  `msix/Assets` (gemaakt uit `desktop/icon.png`). Indienen: `msix/STORE_INDIENEN.md`.
- **Niet getest:** update zoeken/installeren (het bestand staat nog niet op de website), het MSIX-pakket, de AAB in Play.
- **Engels naast Nederlands (v1.0.15):** `core/Lang.kt`: `tr("Nederlands", "English")`; Nederlands als het toestel
  op Nederlands staat, anders Engels (zoals `T` in NVict Pass; hier `tr`, omdat `T` botst met typeparameters).
  **Elke tekst die de gebruiker ziet gaat door `tr(...)`**, ook foutmeldingen in `:core`; een zin die over meer
  regels is opgeknipt heeft per stuk een eigen `tr`, dus elk Engels stuk moet op dezelfde plek aansluiten (spatie
  aan het eind). Niet vertalen: sleutels, bestandsnamen, de labels van `SyncKeys` (anders past de koppelcode niet
  meer). Geen `const val` met een `tr`. De privacyverklaring, de disclaimer en de winkelteksten zijn alleen Nederlands.
  De Engelse teksten zijn door niemand nagelezen en niet op een toestel bekeken (lange woorden kunnen afbreken).
- **Engelse teksten en winkels (v1.0.16):** `legal/privacy_en.txt`, `legal/disclaimer_en.txt` → `web/*_en.html`
  (de app opent de pagina in de taal van het toestel). Winkelteksten NL + EN: `distribution/WINKELTEKSTEN.md`.
- **Store-pakket testen:** het gewone `.msix` is niet ondertekend en dus niet te installeren (0x800B010A, gemeld door
  Neil 13-12-2026). `msix/sign-test.ps1` maakt in de build een kopie met een wegwerpcertificaat;
  `NVictAuth-Store-test-1.0.N.zip` = testpakket + `.cer` + `Installeren.bat`/`Verwijderen.bat` (`msix/test/`).
  Naar de Store gaat het gewone `.msix`, nooit het testpakket.
- **`NVictAuth-NAS-*.zip`** = de server voor de eigen NAS (`nas/`); alleen opnieuw neerzetten als `nas/server.py`
  gewijzigd is (laatst 13-12-2026, kleine aanscherping). Hoort niet op de website of in een winkel.
- **Nog te doen:** productpagina op nvict.nl, schermafbeeldingen.

## Windows via _nvict_build (13-12-2026, wens Neil: zelfde als zijn andere programma's)

**Dit vervangt wat hierboven staat over de MSI, het Store-pakket en de website-zip uit GitHub.**

- **GitHub bouwt alleen nog Android**: release `android-v1.0.<run>` met APK, AAB en `NVictAuth-NAS-*.zip`; de job
  compileert `:desktop` nog wel ter controle. Release-link voor Neil: `.../releases/tag/android-v1.0.N`. Alleen de
  nieuwste Android-release blijft staan; releases van het Windows-programma (`v1.1.0` en hoger) blijven ongemoeid.
- **Windows op de pc van Neil**, zie `BOUWEN.md`: `python build.py --no-sign` → `_nvict_build/release.py NVictAuth`.
  `app_meta.yaml` (`build_command: python tools/build_windows.py` in plaats van PyInstaller; die mogelijkheid is op
  13-12-2026 in `nvict-build` toegevoegd), `version.py` (`APP_VERSION`, begint bij 1.1.0; Gradle leest hem via
  `NVICT_APP_VERSION` of uit het bestand), `release_notes.txt` (u-vorm), `NVict_Auth.iss` (Inno Setup, disclaimer
  als licentie, haalt de oude MSI per gebruiker weg), `msix/AppxManifest.xml` (velden van `_nvict_build`).
  `tools/build_windows.py`: zoekt JDK 17, zet `NVICT_DESKTOP_ONLY` (dan doet `:app` niet mee en is de Android SDK niet
  nodig), draait `:core:test :desktop:createDistributable`, kopieert naar `dist/NVict_Auth/`.
- **Update:** het programma haalt nu `NVict_Auth_Setup.exe` op (uit `nvict_auth_version.json`, met sha256) en start die.
- **Pagina's in de stijl van de website** (wens Neil): `web/make_pages.py` gebruikt `info/disclaimer.html` van de
  website (`C:\Users\NVict Service\NVict\Website\nvict-web`) als sjabloon: kop, menu, voet en opmaak blijven,
  titel en tekst worden vervangen; `<base href="https://www.nvict.nl/info/">` houdt de verwijzingen kloppend.
  `build.py` draait het bij elke build; zonder website (GitHub, sandbox) blijven de pagina's in `web/` zoals ze zijn.
  Verandert het menu van de website, dan opnieuw bouwen. `--simple` geeft de eenvoudige opmaak.
- **Store-pakket testen:** `msix\Testpakket maken.bat` (`msix/sign-test.ps1`) → `Output\storetest\Installeren.bat`.
  Het testpakket uit GitHub (v1.0.16) werkte, met Windows Hello (Neil 13-12-2026).
- **Niet getest:** de hele build op de pc (Gradle via `build_windows.py`, de Inno-installer, het weghalen van de oude
  MSI, de MSIX uit `_nvict_build`), de update via de installer en de pagina's op de echte website.

## Website (13-12-2026)

- De build op de pc van Neil heeft gewerkt (13-12-2026): `software/NVict_Auth/` met `NVict_Auth_Setup.exe` en de vier
  pagina's, `software/updates/nvict_auth_version.json` (1.1.0) en release `v1.1.0` op GitHub. Zijn echte bouwmap is
  niet `SynologyDrive\Apps\NVictPython` (die mappen zijn leeg).
- Productpagina `nvict-auth.html` + `nvict-auth.css` + `images/nvict_auth_logo.png` / `nvict_auth_scherm.jpg` staan in
  de websitemap (bron: `distribution/website/`, gemaakt van `nvict-sync.html`). Op `Software-Download.html` staat
  NVict Auth als extra vak (`id="sec-nvauth"`, kopie van het vak van NVict Sync). Het menu Software heeft geen
  uitklaplijst meer (wens Neil 13-12-2026): op alle 34 pagina's is alleen de link naar `software-download` gebleven;
  een nieuw programma komt dus alleen als vak op die pagina. Het blauwe vak op de productpagina wacht op de links naar de Store en Google Play.

## Schermafbeeldingen voor de winkels (13-12-2026, vraag Neil)

- `distribution/schermafbeeldingen/{android,windows}/{nl,en}/`: de echte schermen met een testkluis (verzonnen
  diensten; nooit echte accounts of klantnamen). Gemaakt door de workflow `Schermafbeeldingen`
  (`.github/workflows/screenshots.yml`, met de hand of als de tests wijzigen), die ze zelf in de repo zet
  (`[skip ci]`). Windows: `desktop/src/test/.../ScreenshotTest.kt` (`ImageComposeScene`, echte `AuthModel` in een
  tijdelijke map, op windows-latest voor de lettertypen). Android: `app/src/test/.../ScreenshotTest.kt` (Robolectric
  + Roborazzi). Beide draaien alleen met `-PshotDir=… -PshotLang=nl|en`.
- Verandert een scherm zichtbaar, draai de workflow dan opnieuw.

## Plan

1. **Fase 1 (v1.0.1, 06-12-2026):** Android-app zoals hierboven. Gebouwd, niet op een toestel getest bij oplevering.
2. **Fase 2a (06-12-2026):** eigen QR-scanner, synchroniseren via de NAS (server + app). De server is lokaal en in de
   build getest tegen de kern; **niet getest op de echte NAS en niet in de app op een toestel**.
3. **Fase 2b (v1.0.6, 06-12-2026):** Windows-programma, zie "Windows-programma" hierboven. Gebouwd, **niets ervan op een pc getest**.
4. Passkeys: bewust niet (besluit Neil 06-12-2026).

## Overzetten uit Authy

Authy kan niet exporteren. Per account bij de dienst de tweestapsverificatie opnieuw instellen en de nieuwe QR-code
in NVict Auth scannen; Authy pas weghalen als alles getest is.

## Pictogram (16-12-2026, wens Neil)

- De ring van de NVict-huisstijl (keuze Neil 16-12-2026 uit een reeks voorbeelden; vervangt het schild met sleutelgat):
  donkere schijf `#0F0F18`, dikke open ring in de kleur van het programma (NVict Auth: `#8B5FD0`) en een wit
  lijnsymbool (schild met vinkje). Alle NVict-programma's hebben zo'n ring met een eigen kleur en symbool. Bron:
  `tools/make_icon.py` (in elk NVict-project hetzelfde bestand, alleen `APP` verschilt); schrijft de Android-vector
  `res/drawable/ic_launcher_foreground.xml`, `desktop/icon.ico`, `desktop/icon.png`,
  `desktop/src/main/resources/icon.png`, `distribution/website/images/nvict_auth_logo.png` en `msix/Assets`.
  Tot en met 32 pixels dikkere lijnen. `nvict_logo.xml` (het logo van NVict op het vergrendelscherm) is niet gewijzigd.
  Niet op een toestel of pc bekeken.
- Titelbalk, taakbalk en systeemvak (17-12-2026): `WindowIcon` kiest de afbeelding die voor die maat getekend is (`desktop/src/main/resources/icons/icon_<maat>.png`, gemaakt door `tools/make_icon.py` › `window_icons`), in plaats van één grote afbeelding te verkleinen (was wazig, gemeld door Neil). Het ontwerp is niet gewijzigd. Niet op een pc bekeken.

## Google Play (17-12-2026)

- De app "NVict Auth" (`nl.nvict.auth`) is aangemaakt in de Play Console (gratis, standaardtaal Nederlands). Ingevuld:
  Nederlandse en Engelse (en-US) naam en teksten uit `distribution/WINKELTEKSTEN.md`, pictogram, functieafbeelding
  (met het ringpictogram), vijf schermafbeeldingen per taal, categorie Tools, contact software@nvict.nl /
  https://nvict.nl, en alle verklaringen bij App-content (privacybeleid, geen advertenties, geen beperkte toegang,
  classificatie "alle leeftijden", doelgroep 13 jaar en ouder, geen gegevensverzameling, geen advertentie-ID,
  handelaarsstatus van toepassing). De vermelding staat als concept: bij de stap Review moet Neil nog kiezen bij
  "Verklaring over AI-items" en opslaan.
- Google eist voor telefoonschermafbeeldingen de verhouding 9:16; daarom tekent `ScreenshotTest` op 432x768 dp bij
  400 dpi (1080x1920). De functieafbeelding is alleen Nederlands.
- Nog niet: de eerste AAB (`android-v1.0.24` of nieuwer, doelversie API 36) in Testen > Interne test (zet Neil er
  zelf in; het bestand is te groot om vanuit een sessie te uploaden), landen kiezen en de aanvraag voor productie.
  De workflow heeft nog geen stap die de AAB zelf naar Play stuurt (NVict Pass en NVict Reader hebben die wel).

