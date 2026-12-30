; windows/installer/yoiya.iss
; Yoiya Windows installer (Inno Setup 6.7+ recommended for Win11 dynamic light/dark style).
; Compiled by CI or locally via:
;   ISCC.exe /DAppVersion=1.0.0 /DSourceDir=<distributable_dir> /DOutputDir=<out_dir> windows\installer\yoiya.iss

#ifndef AppVersion
  #define AppVersion "1.0.0"
#endif
#ifndef SourceDir
  #define SourceDir "..\..\desktopApp\build\compose\binaries\main\app\Yoiya"
#endif
#ifndef OutputDir
  #define OutputDir "..\..\build\installer"
#endif

[Setup]
; Stable AppId GUID: never change across releases so upgrades always overwrite in place.
AppId={{4E7D2B9A-6C31-4F8B-9A42-71D8E5C0F3A1}}
AppName=Yoiya
AppVersion={#AppVersion}
AppPublisher=Yoiya
AppPublisherURL=https://github.com/huanxion/Yoiya
AppSupportURL=https://github.com/huanxion/Yoiya/issues
; Physically separate from user data (%LOCALAPPDATA%\Yoiya\data) by default.
DefaultDirName={localappdata}\Programs\Yoiya
DefaultGroupName=Yoiya
DisableProgramGroupPage=yes
; Default per-user install without UAC prompt; allow user override dialog if needed.
PrivilegesRequired=lowest
PrivilegesRequiredOverridesAllowed=dialog
; Matches DesktopSingleInstance.WINDOWS_APP_MUTEX_NAME in desktopApp.
AppMutex=YoiyaSingleInstanceMutex
; Avoid Inno 6.7 RedirectionGuard leaking into the relaunched app process (per Fushi BUG-6366).
#if VER >= EncodeVer(6,7,0)
RedirectionGuard=no
WizardStyle=modern dynamic windows11 hidebevels
#else
WizardStyle=modern
#endif
OutputDir={#OutputDir}
OutputBaseFilename=yoiya-{#AppVersion}-windows-setup
Compression=lzma2/normal
SolidCompression=yes
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
SetupIconFile=..\..\desktopApp\resources\windows\yoiya.ico
UninstallDisplayIcon={app}\Yoiya.exe

; Optional compile-time code signing hook (signs outer exe, temp installer, and uninstaller).
; Enable via /DYoiyaSignTool /Syoiyasign="<command>"
#ifdef YoiyaSignTool
SignTool=yoiyasign
SignedUninstaller=yes
#endif

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"
#if FileExists(AddBackslash(CompilerPath) + "Languages\ChineseSimplified.isl")
Name: "chinesesimplified"; MessagesFile: "compiler:Languages\ChineseSimplified.isl"
#endif

[CustomMessages]
english.DataRootPageTitle=Data Directory
english.DataRootPageSubTitle=Choose where Yoiya stores your projects, settings, and offline dictionaries.
english.DataRootPageDesc=Keeping user data outside the install folder ensures upgrades and reinstalls never delete your dictionaries or lyrics projects.
english.DataRootLabel=Data folder:
english.ErrNotWritable=Cannot write to the selected folder:
english.ErrDataRootNotAbsolute=Please enter a full absolute path (for example D:\YoiyaData or \\server\share\YoiyaData).
english.ErrDataRootOverlap=The data folder and the application install folder must not be the same or nested inside each other.
english.ErrInstallFolder=Install folder:
english.ErrDataFolder=Data folder:

#if FileExists(AddBackslash(CompilerPath) + "Languages\ChineseSimplified.isl")
chinesesimplified.DataRootPageTitle=数据目录
chinesesimplified.DataRootPageSubTitle=选择 Yoiya 存放项目、设置与离线词典的位置。
chinesesimplified.DataRootPageDesc=将用户数据与程序安装目录分开存放，可确保后续升级或重装不会误删你的词典库和歌词项目。
chinesesimplified.DataRootLabel=数据文件夹：
chinesesimplified.ErrNotWritable=无法写入所选目录：
chinesesimplified.ErrDataRootNotAbsolute=请输入完整的绝对路径（例如 D:\YoiyaData 或 \\server\share\YoiyaData）。
chinesesimplified.ErrDataRootOverlap=数据目录与程序安装目录不能相同或互相包含。
chinesesimplified.ErrInstallFolder=安装目录：
chinesesimplified.ErrDataFolder=数据目录：
#endif

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"

[Files]
Source: "{#SourceDir}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{group}\Yoiya"; Filename: "{app}\Yoiya.exe"
Name: "{autodesktop}\Yoiya"; Filename: "{app}\Yoiya.exe"; Tasks: desktopicon

[Run]
Filename: "{app}\Yoiya.exe"; Description: "{cm:LaunchProgram,Yoiya}"; Flags: nowait postinstall skipifsilent; Check: ShouldLaunchAppAfterInstall

[Code]
var
  DataRootPage: TInputDirWizardPage;
  DataRootPageShown: Boolean;

function DefaultDataDir(): String;
begin
  Result := ExpandConstant('{localappdata}\Yoiya\data');
end;

function BootstrapFilePath(): String;
begin
  Result := ExpandConstant('{localappdata}\Yoiya\data-root.txt');
end;

function HasExistingUserData(): Boolean;
begin
  Result := FileExists(BootstrapFilePath())
    or FileExists(ExpandConstant('{localappdata}\Yoiya\data\yoiya.db'))
    or FileExists(ExpandConstant('{localappdata}\Yoiya\data\transeasy.db'))
    or FileExists(ExpandConstant('{localappdata}\TransEasy\data\transeasy.db'));
end;

function HasCommandLineSwitch(const SwitchName: String): Boolean;
var
  I: Integer;
begin
  Result := False;
  for I := 1 to ParamCount do
  begin
    if CompareText(ParamStr(I), SwitchName) = 0 then
    begin
      Result := True;
      Exit;
    end;
  end;
end;

function ShouldLaunchAppAfterInstall(): Boolean;
begin
  Result := not HasCommandLineSwitch('/YOIYANORELAUNCH');
end;

function IsAbsoluteWindowsPath(const Value: String): Boolean;
begin
  Result := False;
  if Length(Value) < 3 then Exit;
  if Pos('/', Value) > 0 then Exit;
  if (Copy(Value, 2, 2) = ':\') then
    Result := True
  else if (Copy(Value, 1, 2) = '\\') and (Length(Value) >= 4) then
    Result := True;
end;

function NormalizeDir(const Value: String): String;
begin
  Result := Lowercase(RemoveBackslashUnlessRoot(Trim(Value)));
end;

function IsSameOrAncestorDir(const AncestorDir, ChildDir: String): Boolean;
var
  A, C, Prefix: String;
begin
  A := NormalizeDir(AncestorDir);
  C := NormalizeDir(ChildDir);
  if (A = '') or (C = '') then
  begin
    Result := False;
    Exit;
  end;
  if A = C then
  begin
    Result := True;
    Exit;
  end;
  Prefix := AddBackslash(A);
  Result := Copy(C, 1, Length(Prefix)) = Prefix;
end;

function DirIsWritable(const TargetDir: String): Boolean;
var
  Dir, ProbeFile: String;
  CreatedByProbe: Boolean;
begin
  Result := False;
  Dir := RemoveBackslashUnlessRoot(Trim(TargetDir));
  if Dir = '' then Exit;

  CreatedByProbe := not DirExists(Dir);
  if CreatedByProbe then
  begin
    if not ForceDirectories(Dir) then Exit;
  end;

  ProbeFile := AddBackslash(Dir) + '.yoiya-write-probe-' + IntToStr(GetTickCount);
  if SaveStringToFile(ProbeFile, 'ok', False) then
  begin
    DeleteFile(ProbeFile);
    Result := True;
  end;

  if CreatedByProbe then
    RemoveDir(Dir);
end;

procedure InitializeWizard();
begin
  DataRootPageShown := False;
  DataRootPage := CreateInputDirPage(
    wpSelectDir,
    CustomMessage('DataRootPageTitle'),
    CustomMessage('DataRootPageSubTitle'),
    CustomMessage('DataRootPageDesc'),
    False,
    'Yoiya'
  );
  DataRootPage.Add(CustomMessage('DataRootLabel'));
  DataRootPage.Values[0] := DefaultDataDir();
end;

function ShouldSkipPage(PageID: Integer): Boolean;
begin
  Result := False;
  if (DataRootPage <> nil) and (PageID = DataRootPage.ID) then
  begin
    if WizardSilent or HasExistingUserData() then
      Result := True;
  end;
end;

procedure CurPageChanged(CurPageID: Integer);
begin
  if (DataRootPage <> nil) and (CurPageID = DataRootPage.ID) then
    DataRootPageShown := True;
end;

function NextButtonClick(CurPageID: Integer): Boolean;
var
  DataRoot: String;
begin
  Result := True;
  if CurPageID = wpSelectDir then
  begin
    if not DirIsWritable(WizardDirValue) then
    begin
      MsgBox(CustomMessage('ErrNotWritable') + #13#10 + WizardDirValue, mbError, MB_OK);
      Result := False;
    end;
  end
  else if (DataRootPage <> nil) and (CurPageID = DataRootPage.ID) then
  begin
    DataRoot := RemoveBackslashUnlessRoot(Trim(DataRootPage.Values[0]));
    if not IsAbsoluteWindowsPath(DataRoot) then
    begin
      MsgBox(CustomMessage('ErrDataRootNotAbsolute') + #13#10#13#10 + DataRoot, mbError, MB_OK);
      Result := False;
      Exit;
    end;
    if IsSameOrAncestorDir(DataRoot, WizardDirValue)
      or IsSameOrAncestorDir(WizardDirValue, DataRoot) then
    begin
      MsgBox(
        CustomMessage('ErrDataRootOverlap') + #13#10#13#10
          + CustomMessage('ErrInstallFolder') + ' ' + WizardDirValue + #13#10
          + CustomMessage('ErrDataFolder') + ' ' + DataRoot,
        mbError,
        MB_OK
      );
      Result := False;
      Exit;
    end;
    if not DirIsWritable(DataRoot) then
    begin
      MsgBox(CustomMessage('ErrNotWritable') + #13#10 + DataRoot, mbError, MB_OK);
      Result := False;
    end;
  end;
end;

procedure CurStepChanged(CurStep: TSetupStep);
var
  Chosen, MetaDir: String;
  Lines: TArrayOfString;
begin
  if (CurStep = ssPostInstall) and DataRootPageShown and (not WizardSilent) then
  begin
    Chosen := RemoveBackslashUnlessRoot(Trim(DataRootPage.Values[0]));
    if (Chosen <> '') and (NormalizeDir(Chosen) <> NormalizeDir(DefaultDataDir())) then
    begin
      MetaDir := ExtractFileDir(BootstrapFilePath());
      ForceDirectories(MetaDir);
      SetArrayLength(Lines, 1);
      Lines[0] := Chosen;
      if not SaveStringsToUTF8File(BootstrapFilePath(), Lines, False) then
        Log('Failed to write data-root.txt; app will fall back to the default data directory.');
    end;
  end;
end;
