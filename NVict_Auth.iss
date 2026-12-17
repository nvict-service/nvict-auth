; NVict Auth Installer Script (Inno Setup 6)
; Wordt aangeroepen door _nvict_build/release.py met /DVERSION=...
; Handmatig compileren kan ook: ISCC NVict_Auth.iss /DVERSION=1.1.1

#ifndef VERSION
  #define VERSION "1.1.1"
#endif

#define MyAppName "NVict Auth"
#define MyAppVersion VERSION
#define MyAppPublisher "NVict Service"
#define MyAppURL "https://www.nvict.nl"
#define MyAppExeName "NVict Auth.exe"

[Setup]
AppId={{3255583B-40B0-4739-B8E7-00753D2BAD1D}
AppName={#MyAppName}
AppVersion={#MyAppVersion}
AppPublisher={#MyAppPublisher}
AppPublisherURL={#MyAppURL}
AppSupportURL={#MyAppURL}
AppUpdatesURL={#MyAppURL}

DefaultDirName={autopf}\{#MyAppName}
DefaultGroupName={#MyAppName}
DisableProgramGroupPage=yes

OutputDir=Output
OutputBaseFilename=NVict_Auth_Setup
Compression=lzma
SolidCompression=yes

PrivilegesRequired=admin
PrivilegesRequiredOverridesAllowed=dialog
UsedUserAreasWarning=no

SetupIconFile=desktop\icon.ico
; Disclaimer: de gebruiker moet akkoord geven voordat de installatie start.
LicenseFile=legal\disclaimer.txt
UninstallDisplayIcon={app}\{#MyAppExeName}

VersionInfoVersion={#MyAppVersion}.0
VersionInfoCompany={#MyAppPublisher}
VersionInfoDescription=NVict Auth Setup
VersionInfoCopyright=Copyright (c) 2026 {#MyAppPublisher}
VersionInfoProductName={#MyAppName}
VersionInfoProductVersion={#MyAppVersion}.0

WizardStyle=modern
CloseApplications=yes
CloseApplicationsFilter=NVict Auth.exe
RestartApplications=no
ShowLanguageDialog=no
LanguageDetectionMethod=uilanguage

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"; LicenseFile: "legal\disclaimer_en.txt"
Name: "dutch"; MessagesFile: "compiler:Languages\Dutch.isl"

[Files]
Source: "dist\NVict_Auth\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{group}\{#MyAppName}"; Filename: "{app}\{#MyAppExeName}"
Name: "{autodesktop}\{#MyAppName}"; Filename: "{app}\{#MyAppExeName}"; Tasks: desktopicon

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"

[Run]
Filename: "{app}\{#MyAppExeName}"; Description: "{cm:LaunchProgram,{#StringChange(MyAppName, '&', '&&')}}"; Flags: nowait postinstall skipifsilent

[InstallDelete]
; Bestanden van een vorige versie die er niet meer bij horen
Type: filesandordirs; Name: "{app}\app"
Type: filesandordirs; Name: "{app}\runtime"

[Code]
function GetUninstallString(): String;
var
  sUnInstPath: String;
  sUnInstallString: String;
begin
  sUnInstPath := ExpandConstant('Software\Microsoft\Windows\CurrentVersion\Uninstall\{#emit SetupSetting("AppId")}_is1');
  sUnInstallString := '';
  if not RegQueryStringValue(HKLM, sUnInstPath, 'UninstallString', sUnInstallString) then
    RegQueryStringValue(HKCU, sUnInstPath, 'UninstallString', sUnInstallString);
  Result := sUnInstallString;
end;

// De eerste versies van NVict Auth hadden een MSI-installatie per gebruiker. Die gaat weg, zodat het programma er
// niet twee keer staat. De codes en instellingen (%APPDATA%\NVict Auth) blijven staan.
procedure RemoveOldMsi();
var
  Names: TArrayOfString;
  I, iResultCode: Integer;
  sKey, sName: String;
  dwMsi: Cardinal;
begin
  sKey := 'Software\Microsoft\Windows\CurrentVersion\Uninstall';
  if RegGetSubkeyNames(HKCU, sKey, Names) then
    for I := 0 to GetArrayLength(Names) - 1 do
      if (Length(Names[I]) = 38) and (Names[I][1] = '{') then
        if RegQueryStringValue(HKCU, sKey + '\' + Names[I], 'DisplayName', sName) and (sName = 'NVict Auth') then
          if RegQueryDWordValue(HKCU, sKey + '\' + Names[I], 'WindowsInstaller', dwMsi) and (dwMsi = 1) then
            Exec(ExpandConstant('{sys}\msiexec.exe'), '/x ' + Names[I] + ' /qn /norestart', '', SW_HIDE, ewWaitUntilTerminated, iResultCode);
end;

procedure CurStepChanged(CurStep: TSetupStep);
var
  sUnInstallString: String;
  iResultCode: Integer;
begin
  if CurStep = ssInstall then
  begin
    Exec(ExpandConstant('{sys}\taskkill.exe'), '/F /IM "NVict Auth.exe" /T', '', SW_HIDE, ewWaitUntilTerminated, iResultCode);
    RemoveOldMsi();
    sUnInstallString := GetUninstallString();
    if sUnInstallString <> '' then
    begin
      sUnInstallString := RemoveQuotes(sUnInstallString);
      Exec(sUnInstallString, '/SILENT /NORESTART /SUPPRESSMSGBOXES', '', SW_HIDE, ewWaitUntilTerminated, iResultCode);
    end;
  end;
end;
