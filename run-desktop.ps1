$localEnv = Join-Path $PSScriptRoot "local.env.ps1"
if (Test-Path $localEnv) {
    . $localEnv
}
& (Join-Path $PSScriptRoot "gradlew.bat") :desktopApp:run @args
