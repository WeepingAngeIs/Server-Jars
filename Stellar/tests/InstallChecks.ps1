# Synthetic app and Start menu folders only. Never launch the shortcuts.
$ErrorActionPreference='Stop'
if ($env:GITHUB_ACTIONS -cne 'true' -or !$env:RUNNER_TEMP) { throw 'Use the isolated Windows runner.' }
$source=Split-Path $PSScriptRoot
$manifest=@(& (Join-Path $source 'Install.ps1') -Action Files)
if (!$manifest.Count -or @($manifest | Where-Object {$_ -notmatch '^[a-zA-Z][a-zA-Z0-9.]+$' -or $_ -match 'local|layout.json|private'}).Count) {
    throw 'Review package names.'
}
function New-StellarFixture {
    $script:id=[Guid]::NewGuid().ToString('N')
    $script:root=Join-Path $env:RUNNER_TEMP ('StellarInstall-'+$id)
    $script:kit=Join-Path $root 'Extracted copy'
    $script:local=Join-Path $root 'Local'
    $script:programs=Join-Path $root 'Programs'
    $script:app=Join-Path $local 'Stellar Desktop'
    $script:menu=Join-Path $programs 'Stellar'
    $script:entry=Join-Path $kit 'Install.ps1'
    [void][IO.Directory]::CreateDirectory($root)
    foreach ($folder in $kit,$local,$programs) {[void][IO.Directory]::CreateDirectory($folder)}
    foreach ($name in $manifest) {Copy-Item -LiteralPath (Join-Path $source $name) -Destination $kit}
}
function Invoke-StellarKit([string]$Mode) { & $entry -Action $Mode -FixtureId $id }
function Assert-StellarRejected([scriptblock]$Operation,[string]$Pattern) {
    try { &$Operation | Out-Null } catch {
        if ($_.Exception.Message -notmatch $Pattern) {throw}
        return
    }
    throw 'An unsafe installation action succeeded.'
}
function Assert-StellarFileText($path,$text) {
    if ([IO.File]::ReadAllText($path) -cne $text) { throw 'Unexpected change to a fixture.' }
}
function Assert-StellarIntact {
    if (!(Test-Path -LiteralPath $app) -or !(Test-Path -LiteralPath $menu)) {throw 'A rejected action changed the active installation.'}
}
New-StellarFixture
Assert-StellarRejected {& $entry -Action Install -FixtureId '..'} 'Invalid hosted fixture'
Invoke-StellarKit Plan | Out-Null
if ([IO.Directory]::GetFileSystemEntries($local).Length -or [IO.Directory]::GetFileSystemEntries($programs).Length) {
    throw 'Plan must be read-only.'
}
[IO.File]::WriteAllText((Join-Path $kit 'unrelated.txt'),'stay here')
Invoke-StellarKit Install | Out-Null
if ([IO.Directory]::GetFileSystemEntries($app).Length -ne ($manifest.Count+1) -or
    [IO.Directory]::GetFileSystemEntries($menu).Length -ne 3 -or
    (Test-Path -LiteralPath (Join-Path $app 'unrelated.txt'))) {throw 'Unexpected installation contents.'}
foreach ($name in $manifest) {
    if ((Get-FileHash -LiteralPath (Join-Path $app $name)).Hash -cne (Get-FileHash -LiteralPath (Join-Path $kit $name)).Hash) {
        throw 'The installed app differs from its package.'
    }
}
$shell=New-Object -ComObject WScript.Shell
try {
    $expected=@{'Stellar.lnk'='Desktop.cmd';'Stellar Night.lnk'='Night.cmd';'Stellar Launcher.lnk'='Open.cmd'}
    foreach ($name in $expected.Keys) {
        $link=$shell.CreateShortcut((Join-Path $menu $name))
        try {
            if ($link.TargetPath -ne (Join-Path $app $expected[$name]) -or $link.WorkingDirectory -ne $app -or $link.Arguments) {
                throw 'Shortcut target, arguments or working directory changed.'
            }
        } finally {[void][Runtime.InteropServices.Marshal]::ReleaseComObject($link)}
    }
} finally {[void][Runtime.InteropServices.Marshal]::ReleaseComObject($shell)}
Assert-StellarRejected {Invoke-StellarKit Install} 'already in use'
Assert-StellarIntact
[IO.File]::WriteAllText((Join-Path $app 'Desktop.layout.json'),'saved in app')
Invoke-StellarKit Uninstall | Out-Null
$retired=[IO.Directory]::GetDirectories($local)
if ($retired.Count -ne 1 -or (Test-Path -LiteralPath $app) -or [IO.Directory]::GetFileSystemEntries($programs).Length) {
    throw 'Incorrect removal.'
}
Assert-StellarFileText (Join-Path $retired[0] 'Desktop.layout.json') 'saved in app'
Assert-StellarFileText (Join-Path $kit 'unrelated.txt') 'stay here'
Write-Output 'PASS read-only plan, files, three user shortcuts, duplicate refusal and removal preserving saved layout'
foreach ($name in 'Local.json','Desktop.local.json','Desktop.layout.json') {
    [IO.File]::WriteAllText((Join-Path $kit $name),'private fixture')
}
Invoke-StellarKit Install | Out-Null
foreach ($name in 'Local.json','Desktop.local.json','Desktop.layout.json') {
    Assert-StellarFileText (Join-Path $app $name) 'private fixture'
}
[IO.File]::WriteAllText((Join-Path $app 'Local.json'),'changed by user')
& (Join-Path $app 'Install.ps1') -Action Uninstall -FixtureId $id | Out-Null
$latest=@([IO.Directory]::GetDirectories($local) | Where-Object {$_ -ne $retired[0]})
if ($latest.Count -ne 1) {throw 'The previous archive was not preserved.'}
Assert-StellarFileText (Join-Path $latest[0] 'Local.json') 'changed by user'
Assert-StellarFileText (Join-Path $kit 'Local.json') 'private fixture'
Write-Output 'PASS private fixture copy, independent edits and removal from installed script'
New-StellarFixture
[IO.File]::WriteAllText($menu,'occupied')
Assert-StellarRejected {Invoke-StellarKit Install} 'already in use'
Assert-StellarFileText $menu 'occupied'
if (Test-Path -LiteralPath $app) {throw 'Created a partial installation.'}
New-StellarFixture
Invoke-StellarKit Install | Out-Null
[IO.File]::AppendAllText((Join-Path $app 'Workspace.cs'),'fixture change')
Assert-StellarRejected {Invoke-StellarKit Uninstall} 'changed'
Assert-StellarIntact
New-StellarFixture
Invoke-StellarKit Install | Out-Null
[IO.File]::WriteAllText((Join-Path $menu 'my-file.txt'),'mine')
Assert-StellarRejected {Invoke-StellarKit Uninstall} 'unrecognized'
Assert-StellarIntact
Assert-StellarFileText (Join-Path $menu 'my-file.txt') 'mine'
New-StellarFixture
Invoke-StellarKit Install | Out-Null
[IO.File]::WriteAllText((Join-Path $app 'Stellar.install.txt'),'..\outside')
Assert-StellarRejected {Invoke-StellarKit Uninstall} 'changed'
Assert-StellarIntact
New-StellarFixture
$outside=Join-Path $root 'Other folder'
[void][IO.Directory]::CreateDirectory($outside)
[IO.File]::WriteAllText((Join-Path $outside 'keep.txt'),'mine')
New-Item -ItemType Junction -Path (Join-Path $kit 'Local.json') -Target $outside | Out-Null
Assert-StellarRejected {Invoke-StellarKit Install} 'ordinary local'
New-Item -ItemType Junction -Path $app -Target $outside | Out-Null
Assert-StellarRejected {Invoke-StellarKit Uninstall} 'linked'
Assert-StellarFileText (Join-Path $outside 'keep.txt') 'mine'
Write-Output 'PASS collision, modified code, unknown files, altered receipt, and linked folders refused'
