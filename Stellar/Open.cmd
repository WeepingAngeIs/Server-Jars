@echo off
setlocal DisableDelayedExpansion
set "view=%~dp0example.json"
if exist "%~dp0Local.json" set "view=%~dp0Local.json"
"%SystemRoot%\System32\WindowsPowerShell\v1.0\powershell.exe" -NoLogo -NoProfile -NonInteractive -STA -File "%~dp0Stellar.ps1" -Action Open -PreviewSettings "%view%"
