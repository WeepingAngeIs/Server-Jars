# Static regression guards complement actual form inspection and launch interception.
$folder = Split-Path $PSScriptRoot
$entry = Join-Path $folder 'Stellar.ps1'
$tokens = $null
$parseErrors = $null
$ast = [Management.Automation.Language.Parser]::ParseFile($entry,[ref]$tokens,[ref]$parseErrors)
$commands = $ast.FindAll({param($node) $node -is [Management.Automation.Language.CommandAst]},$true)
if ($parseErrors -or @($commands | Where-Object { $_.GetCommandName() -notin 'ForEach-Object','Join-Path','Add-Type' }).Count) {
    throw 'Review entry point commands.'
}
$batch = Get-Content -LiteralPath (Join-Path $folder 'Open.cmd')
if ($batch.Count -ne 5 -or $batch[0] -ne '@echo off' -or $batch[1] -ne 'setlocal DisableDelayedExpansion' -or
    $batch[2] -ne 'set "view=%~dp0example.json"' -or
    $batch[3] -ne 'if exist "%~dp0Local.json" set "view=%~dp0Local.json"' -or
    $batch[4] -ne '"%SystemRoot%\System32\WindowsPowerShell\v1.0\powershell.exe" -NoLogo -NoProfile -NonInteractive -STA -File "%~dp0Stellar.ps1" -Action Open -PreviewSettings "%view%"') {
    throw 'Review session entry arguments.'
}
$source = foreach ($name in 'Desktop.cs','Session.cs','Storage.cs','Stellar.ps1') {
    Get-Content -LiteralPath (Join-Path $folder $name) -Raw
}
$deny = 'credential|password|securestring|logonuser|autoadminlogon|netuser|winlogon|windowsidentity|impersonat|principalcontext|security\.principal|runas|username|messagebox|inputbox|textbox|showdialog|system\.net|webclient|httprequest|socket|webview|microsoft\.win32\.registry|registrykey|set-executionpolicy|read-host'
if ($source -match $deny) { throw 'Review added account, network, policy or prompt surface.' }
if ([regex]::Matches(($source -join ' '),'Process\s*\.\s*Start\s*\(').Count -ne 1) {
    throw 'Application launches must use the single reviewed handoff.'
}
Write-Output 'PASS noninteractive local entry and source guard for identity, prompts, network and extra process launches'
