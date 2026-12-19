@echo off
setlocal DisableDelayedExpansion
set "entry=%~dp0Install.ps1"
cd /d "%SystemRoot%" || exit /b 1
(
    "%SystemRoot%\System32\WindowsPowerShell\v1.0\powershell.exe" -NoLogo -NoProfile -NonInteractive -STA -File "%entry%" -Action Uninstall
    if errorlevel 1 (
        echo Stellar stopped. Review the message above and the installation guide.
        pause
        exit /b 1
    )
    pause
    exit /b 0
)
