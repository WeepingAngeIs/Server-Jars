@echo off
setlocal DisableDelayedExpansion
set "entry=%~dp0Install.ps1"
set "action="
if "%~1"=="" set "action=Install"
if /i "%~1"=="plan" set "action=Plan"
if /i "%~1"=="plan-update" set "action=PlanUpdate"
if /i "%~1"=="update" set "action=Update"
if /i "%~1"=="plan-undo" set "action=PlanUndo"
if /i "%~1"=="undo" set "action=UndoUpdate"
if not "%~2"=="" set "action="
if not defined action (
    echo Run Install.cmd alone to install, or choose plan, plan-update, update, plan-undo or undo.
    exit /b 1
)
cd /d "%SystemRoot%" || exit /b 1
(
    "%SystemRoot%\System32\WindowsPowerShell\v1.0\powershell.exe" -NoLogo -NoProfile -NonInteractive -STA -File "%entry%" -Action %action%
    if errorlevel 1 (
        echo Stellar stopped. Review the message above and the installation guide.
        pause
        exit /b 1
    )
    pause
    exit /b 0
)
