# Only the hosted Windows job starts a fresh shell. No app tiles are clicked.
$ErrorActionPreference = 'Stop'
if ($env:GITHUB_ACTIONS -ne 'true') { return }
$project = Split-Path $PSScriptRoot
$stage = Join-Path $env:RUNNER_TEMP ('Stellar entry ' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $stage | Out-Null
foreach ($item in 'Open.cmd','Stellar.ps1','Session.cs','Desktop.cs','Storage.cs') {
    Copy-Item -LiteralPath (Join-Path $project $item) -Destination $stage
}
# Only Local.json is present. Falling back to the example would fail.
$view = Join-Path $stage 'Local.json'
Copy-Item -LiteralPath (Join-Path $project 'example.json') -Destination $view
$original = (Get-FileHash -LiteralPath $view).Hash
$watch = [Diagnostics.Stopwatch]::StartNew()
$wrapper = Start-Process -FilePath $env:ComSpec -ArgumentList '/d','/c','Open.cmd' -WorkingDirectory $stage -WindowStyle Hidden -PassThru
$child = $null
while ($watch.Elapsed.TotalSeconds -lt 25 -and !$wrapper.HasExited) {
    if (!$child) {
        $owned = Get-CimInstance Win32_Process -Filter "ParentProcessId=$($wrapper.Id) AND Name='powershell.exe'"
        if ($owned -and $owned.CommandLine.Contains($view)) {
            $child = Get-Process -Id $owned.ProcessId
        }
    }
    if ($child) {
        $child.Refresh()
        if ($child.HasExited) { break }
        if ($child.MainWindowTitle -ceq 'Stellar') { break }
    }
    Start-Sleep -Milliseconds 50
}
$watch.Stop()
if (!$child -or $child.HasExited -or $child.MainWindowTitle -cne 'Stellar') {
    throw 'The noninteractive entry did not reach the expected form.'
}
$privateMiB = [math]::Round($child.PrivateMemorySize64 / 1MB,1)
if (!$child.CloseMainWindow() -or !$wrapper.WaitForExit(10000) -or $wrapper.ExitCode -ne 0) {
    throw 'Launcher did not exit cleanly.'
}
if ((Get-FileHash -LiteralPath $view).Hash -ne $original -or (Get-ChildItem -LiteralPath $stage -Force).Count -ne 6) {
    throw 'Staged launcher files changed.'
}
Write-Output "PASS fresh Open.cmd to detected form $($watch.ElapsedMilliseconds) ms, shell private memory $privateMiB MiB, clean exit"
