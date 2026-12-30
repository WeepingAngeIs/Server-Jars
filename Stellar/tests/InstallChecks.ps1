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
function New-StellarLegacyCopy([switch]$Room,[switch]$Thermal) {
    # Rebuild the original 26-file receipt independently, including the original
    # shortcut order. The application files are inert synthetic stand-ins.
    $legacy=@(
        'Install.cmd','Uninstall.cmd','Install.ps1','Install.md','README.md','Benchmarks.md',
        'Desktop.cmd','Night.cmd','Desktop.ps1','Desktop.example.json','Workspace.Types.ps1',
        'Workspace.cs','Basics.cs','Frames.cs','Interaction.cs','Landscape.cs','Layout.cs',
        'Monitor.cs','Pictures.cs','Play.cs',
        'Open.cmd','Stellar.ps1','example.json','Session.cs','Storage.cs','Desktop.cs'
    )
    if ($Room) {$legacy+=@('GameRoom.cs')}
    if ($Thermal) {$legacy+=@('Thermal.cs')}
    [void][IO.Directory]::CreateDirectory($app)
    [void][IO.Directory]::CreateDirectory($menu)
    $lines=@('Stellar.Desktop/1')
    foreach ($name in $legacy) {
        $path=Join-Path $app $name
        [IO.File]::WriteAllText($path,'earlier '+$name)
        $lines+=((Get-FileHash -LiteralPath $path).Hash+'  '+$name)
    }
    foreach ($name in 'Stellar.lnk','Stellar Night.lnk','Stellar Launcher.lnk') {
        $path=Join-Path $menu $name
        [IO.File]::WriteAllText($path,'synthetic link')
        $lines+=((Get-FileHash -LiteralPath $path).Hash+'  '+$name)
    }
    [IO.File]::WriteAllText((Join-Path $app 'Stellar.install.txt'),($lines -join [Environment]::NewLine))
    [IO.File]::WriteAllText((Join-Path $app 'Desktop.layout.json'),'original layout')
    [IO.File]::WriteAllText((Join-Path $app 'Desktop.local.json'),'original catalog')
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
Assert-StellarRejected {Invoke-StellarKit Update} 'changed'
Assert-StellarIntact
New-StellarFixture
Invoke-StellarKit Install | Out-Null
[IO.File]::WriteAllText((Join-Path $menu 'my-file.txt'),'mine')
Assert-StellarRejected {Invoke-StellarKit Uninstall} 'unrecognized'
Assert-StellarRejected {Invoke-StellarKit PlanUpdate} 'unrecognized'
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

New-StellarFixture
New-StellarLegacyCopy
foreach ($name in 'Local.json','Desktop.local.json','Desktop.layout.json') {
    [IO.File]::WriteAllText((Join-Path $kit $name),'unrelated preferences')
}
Assert-StellarRejected {Invoke-StellarKit PlanUndo} 'No previous version'
Invoke-StellarKit PlanUpdate | Out-Null
if ([IO.Directory]::GetDirectories($local).Length -ne 1) {throw 'Update review created a folder.'}
Assert-StellarFileText (Join-Path $app 'Workspace.cs') 'earlier Workspace.cs'
Invoke-StellarKit Update | Out-Null
Assert-StellarIntact
$prior=@([IO.Directory]::GetDirectories($local,'Stellar Desktop - previous *'))
if ($prior.Count -ne 1 -or !(Test-Path -LiteralPath (Join-Path $app 'GameRoom.cs'))) {throw 'Legacy update incomplete.'}
Assert-StellarFileText (Join-Path $prior[0] 'Workspace.cs') 'earlier Workspace.cs'
Assert-StellarFileText (Join-Path $app 'Desktop.layout.json') 'original layout'
Assert-StellarFileText (Join-Path $app 'Desktop.local.json') 'original catalog'
if (Test-Path -LiteralPath (Join-Path $app 'Local.json')) {throw 'A missing local preference was imported.'}
Assert-StellarFileText (Join-Path $menu 'Stellar.lnk') 'synthetic link'
Assert-StellarRejected {& (Join-Path $app 'Install.ps1') -Action Update -FixtureId $id} 'separate'
[IO.File]::WriteAllText((Join-Path $app 'Desktop.layout.json'),'second layout')
Invoke-StellarKit PlanUndo | Out-Null
if ([IO.Directory]::GetDirectories($local).Length -ne 2) {throw 'Undo review changed the folders.'}
Assert-StellarFileText (Join-Path $app 'Desktop.layout.json') 'second layout'
Invoke-StellarKit Update | Out-Null
[IO.File]::WriteAllText((Join-Path $app 'Desktop.layout.json'),'third layout')
Invoke-StellarKit UndoUpdate | Out-Null
Assert-StellarFileText (Join-Path $app 'Desktop.layout.json') 'second layout'
Invoke-StellarKit UndoUpdate | Out-Null
Assert-StellarFileText (Join-Path $app 'Desktop.layout.json') 'original layout'
Assert-StellarFileText (Join-Path $app 'Workspace.cs') 'earlier Workspace.cs'
Assert-StellarFileText (Join-Path $menu 'Stellar.lnk') 'synthetic link'
$undone=@([IO.Directory]::GetDirectories($local,'Stellar Desktop - undone *'))
$copies=@($undone | ForEach-Object {[IO.File]::ReadAllText((Join-Path $_ 'Desktop.layout.json'))})
if ($copies.Count -ne 2 -or $copies -notcontains 'third layout' -or $copies -notcontains 'second layout') {
    throw 'Undo lost a saved layout.'
}
Invoke-StellarKit Uninstall | Out-Null
Write-Output 'PASS read-only update plans, legacy receipt, existing and absent preferences, two updates and two undos'

New-StellarFixture
New-StellarLegacyCopy -Room
Invoke-StellarKit Update | Out-Null
if (!(Test-Path -LiteralPath (Join-Path $app 'Thermal.cs'))) {throw 'Thermal update missing.'}
Assert-StellarFileText (Join-Path $app 'Desktop.layout.json') 'original layout'
Invoke-StellarKit UndoUpdate | Out-Null
Assert-StellarFileText (Join-Path $app 'GameRoom.cs') 'earlier GameRoom.cs'
if (Test-Path -LiteralPath (Join-Path $app 'Thermal.cs')) {throw 'Undo retained new code.'}
Write-Output 'PASS previous Game Room package update and restore with layout intact'

New-StellarFixture
New-StellarLegacyCopy -Room -Thermal
Invoke-StellarKit Update | Out-Null
if (!(Test-Path -LiteralPath (Join-Path $app 'Gear.cs'))) {throw 'Gear update missing.'}
Assert-StellarFileText (Join-Path $app 'Desktop.layout.json') 'original layout'
Invoke-StellarKit UndoUpdate | Out-Null
Assert-StellarFileText (Join-Path $app 'Thermal.cs') 'earlier Thermal.cs'
if (Test-Path -LiteralPath (Join-Path $app 'Gear.cs')) {throw 'Undo retained gear code.'}
Write-Output 'PASS temperature package update and restore with layout intact'

New-StellarFixture
Invoke-StellarKit Install | Out-Null
Assert-StellarRejected {& $entry -Action Update -FixtureId $id -TestActivationFailure} 'Previous copy restored'
Assert-StellarIntact
Invoke-StellarKit PlanUpdate | Out-Null
Invoke-StellarKit Update | Out-Null
Assert-StellarRejected {& $entry -Action UndoUpdate -FixtureId $id -TestActivationFailure} 'Previous copy restored'
Invoke-StellarKit PlanUndo | Out-Null
$prior=@([IO.Directory]::GetDirectories($local,'Stellar Desktop - previous *'))
if ($prior.Count -ne 1) {throw 'Unexpected rollback archive count.'}
[IO.File]::WriteAllText((Join-Path $prior[0] 'Local.json'),'changed after archival')
Assert-StellarRejected {Invoke-StellarKit UndoUpdate} 'archive changed'
Assert-StellarIntact
Assert-StellarFileText (Join-Path $prior[0] 'Local.json') 'changed after archival'
Invoke-StellarKit Uninstall | Out-Null
Write-Output 'PASS interrupted update and undo restored prior versions, altered archive rejected, updated copy removed'
