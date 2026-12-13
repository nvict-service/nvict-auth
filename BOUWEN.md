# NVict Auth voor Windows bouwen (op de pc, via _nvict_build)

Zelfde werkwijze als NVict Pass en de andere NVict-programma's.

## Eenmalig

In één keer: in de map `_nvict_build` eerst `git pull`, dan dubbelklikken op `NVict Auth instellen.bat`. Dat doet
de stappen hieronder en draait de eerste build. Met de hand:

1. Deze repo staat als map `NVict-Auth` naast `_nvict_build`:
   `C:\Users\NVict Service\Documents\Apps\NVictPython\NVict-Auth`
   (`git clone https://github.com/nvict-service/nvict-auth NVict-Auth`).
2. `_nvict_build` bijwerken (`git pull`): daar staat NVict Auth in `apps.yaml` en zit de stap voor een eigen
   bouwopdracht in.
3. JDK 17 installeren: `winget install EclipseAdoptium.Temurin.17.JDK`. De Android SDK is niet nodig.
4. Inno Setup 6 en de Windows SDK staan er al voor de andere programma's.

## Een nieuwe versie

1. Versienummer in `version.py` ophogen en `release_notes.txt` bijwerken.
2. `python build.py --no-sign`
   - maakt de privacyverklaring en disclaimer opnieuw in de stijl van de website (`web/make_pages.py`);
   - bouwt het programma met Gradle (`tools/build_windows.py` → `dist\NVict_Auth\`), de eerste keer duurt dat
     langer omdat Gradle alles moet ophalen;
   - maakt `Output\NVict_Auth_Setup.exe`, controleert hem, maakt `Output\NVictAuth.msix` en
     `dist\updates\nvict_auth_version.json`;
   - zet de installer, de pagina's en het versiebestand in de websitemap (`software\NVict_Auth\` en
     `software\updates\`). Online zetten doet u zelf.
3. Store-pakket testen: `msix\Testpakket maken.bat`, daarna `Output\storetest\Installeren.bat`.
4. Naar de Store gaat `Output\NVictAuth.msix`.

Alleen een deel: `python build.py --no-sign --only exe,installer` of `--no-website`.

De Android-app (APK en AAB) bouwt GitHub bij elke push; die staat in de release `android-v1.0.N`.
