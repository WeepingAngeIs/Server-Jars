#requires -Version 5.1
[CmdletBinding()]
param(
    [ValidateSet('Plan','Files','Install','Uninstall','PlanUpdate','Update','PlanUndo','UndoUpdate')]
    [string] $Action='Plan',
    [string] $FixtureId='',
    [Parameter(DontShow=$true)][switch] $TestActivationFailure
)
$ErrorActionPreference='Stop'
Set-StrictMode -Version Latest
# This list is also the packaging contract. Never enumerate the source tree for deployment.
# The 26-file package from 75411f4 is a supported update source.
$originalPackage=@(
    'Install.cmd','Uninstall.cmd','Install.ps1','Install.md','README.md','Benchmarks.md',
    'Desktop.cmd','Night.cmd','Desktop.ps1','Desktop.example.json','Workspace.Types.ps1',
    'Workspace.cs','Basics.cs','Frames.cs','Interaction.cs','Landscape.cs','Layout.cs',
    'Monitor.cs','Pictures.cs','Play.cs',
    'Open.cmd','Stellar.ps1','example.json','Session.cs','Storage.cs','Desktop.cs'
)
$roomPackage=$originalPackage+@('GameRoom.cs')
$thermalPackage=$roomPackage+@('Thermal.cs')
$package=$thermalPackage+@('Gear.cs')
if ($Action -eq 'Files') { $package; return }
if ($PSVersionTable.PSEdition -ne 'Desktop') { throw 'Use Install.cmd with Windows PowerShell 5.1.' }
$configs=@('Desktop.local.json','Desktop.layout.json','Local.json')
$receipt='Stellar.install.txt'
$previous='Stellar.previous.txt'
$entries=[ordered]@{'Stellar.lnk'='Desktop.cmd'; 'Stellar Night.lnk'='Night.cmd'; 'Stellar Launcher.lnk'='Open.cmd'}
$unsafe=[IO.FileAttributes]::ReparsePoint -bor [IO.FileAttributes]::Offline

function Assert-StellarFolder([string]$Path) {
    if ($Path -notmatch '^[A-Za-z]:\\' -or $Path.IndexOf(':',2) -ge 0 -or
        [IO.Path]::GetFullPath($Path) -cne $Path -or
        [IO.DriveInfo]::new([IO.Path]::GetPathRoot($Path)).DriveType -ne [IO.DriveType]::Fixed) {
        throw 'Use a normal folder on a fixed local drive.'
    }
    $part=[IO.Path]::GetPathRoot($Path)
    foreach ($segment in $Path.Substring(3).Split('\')) {
        if (!$segment -or $segment.EndsWith(' ') -or $segment.EndsWith('.')) {throw 'Unsupported folder name.'}
        $part=[IO.Path]::Combine($part,$segment)
        $attr=[IO.File]::GetAttributes($part)
        if (($attr -band $unsafe) -or !($attr -band [IO.FileAttributes]::Directory)) {
            throw 'A folder is linked, offline or unavailable. Try the portable app.'
        }
    }
}
function Assert-StellarFile([string]$Path) {
    $attr=[IO.File]::GetAttributes($Path)
    if (($attr -band ($unsafe -bor [IO.FileAttributes]::Directory)) -or
        [IO.FileInfo]::new($Path).Length -gt 2MB) {
        throw 'Expected an ordinary local package file.'
    }
}
function Test-StellarEntry([string]$Parent,[string]$Name) {
    return [IO.Directory]::GetFileSystemEntries($Parent,$Name).Length -gt 0
}
function Assert-StellarContents([string]$Root,[string[]]$Allowed) {
    Assert-StellarFolder $Root
    foreach ($file in [IO.Directory]::GetFileSystemEntries($Root)) {
        if ([IO.Path]::GetFileName($file) -cnotin $Allowed) {
            throw 'An unrecognized item is present. Keep the folder intact and review its contents.'
        }
        Assert-StellarFile $file
    }
}
function Get-StellarReceipt([string]$AppPath,[string]$LinksPath,[string[]]$Manifest=$package) {
    # Rebuild from fixed names. Never use paths or instructions supplied by a receipt.
    $lines=@('Stellar.Desktop/1')
    foreach ($root in $AppPath,$LinksPath) {
        $names=if ($root -eq $AppPath) {$Manifest} else {$entries.Keys}
        foreach ($name in $names) {
            $file=[IO.Path]::Combine($root,$name)
            Assert-StellarFile $file
            $lines+=((Get-FileHash -Algorithm SHA256 -LiteralPath $file).Hash+'  '+$name)
        }
    }
    return $lines -join [Environment]::NewLine
}
function Get-StellarState([string]$Folder) {
    Assert-StellarContents $Folder $allowed
    Assert-StellarContents $links $entries.Keys
    $names=$originalPackage
    if (Test-StellarEntry $Folder 'GameRoom.cs') {
        $names=$roomPackage
        if (Test-StellarEntry $Folder 'Thermal.cs') {$names=$thermalPackage}
        if (Test-StellarEntry $Folder 'Gear.cs') {
            if (!(Test-StellarEntry $Folder 'Thermal.cs')) {throw 'Incomplete update. No files were replaced.'}
            $names=$package
        }
        if (Test-StellarEntry $Folder $previous) {$names+=@($previous)}
    } elseif ((Test-StellarEntry $Folder $previous) -or (Test-StellarEntry $Folder 'Thermal.cs') -or (Test-StellarEntry $Folder 'Gear.cs')) {
        throw 'Incomplete update. No files were replaced.'
    }
    $marker=[IO.Path]::Combine($Folder,$receipt)
    Assert-StellarFile $marker
    if ([IO.File]::ReadAllText($marker) -cne (Get-StellarReceipt $Folder $links $names)) {
        throw 'The installation or its shortcuts changed. Check the original copy before continuing.'
    }
    # Personal files are editable while installed. Freeze their state only for
    # this transaction, so a concurrent save or an edited archive stops the swap.
    $state=@((Get-FileHash -LiteralPath $marker -Algorithm SHA256).Hash)
    foreach ($name in $configs) {
        $value='absent'
        if (Test-StellarEntry $Folder $name) {
            $path=[IO.Path]::Combine($Folder,$name)
            Assert-StellarFile $path
            $value=(Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash
        }
        $state+=@($value)
    }
    return $state -join ' '
}
function Write-StellarMarker([string]$Folder,[string]$Name,[string]$Text) {
    $stream=[IO.File]::Open([IO.Path]::Combine($Folder,$Name),[IO.FileMode]::CreateNew,[IO.FileAccess]::Write)
    try {
        $bytes=[Text.Encoding]::UTF8.GetBytes($Text)
        $stream.Write($bytes,0,$bytes.Length)
    } finally {$stream.Dispose()}
}
function Move-StellarFolder([string]$From,[string]$To,[string[]]$Allowed) {
    Assert-StellarContents $From $Allowed
    $parent=[IO.Path]::GetDirectoryName($To)
    Assert-StellarFolder $parent
    if (Test-StellarEntry $parent ([IO.Path]::GetFileName($To))) {throw 'Destination is occupied. No overwrite.'}
    [IO.Directory]::Move($From,$To)
}
function Switch-StellarVersion([string]$Incoming,[string]$IncomingState,[string]$Outgoing,[string]$CurrentState) {
    # Use same-volume, no-overwrite directory renames. No link changes and no
    # recursive cleanup. Post-check the first rename before activating the copy.
    if ((Get-StellarState $app) -cne $CurrentState -or (Get-StellarState $Incoming) -cne $IncomingState) {
        throw 'The app or settings changed during review. Close Stellar and retry.'
    }
    Write-Output ('The previous copy will remain in  '+$Outgoing)
    Move-StellarFolder $app $Outgoing $allowed
    try {
        if ($TestActivationFailure) {throw 'Synthetic activation interruption.'}
        if ((Get-StellarState $Outgoing) -cne $CurrentState -or (Get-StellarState $Incoming) -cne $IncomingState) {
            throw 'The app or settings changed during activation.'
        }
        Move-StellarFolder $Incoming $app $allowed
    } catch {
        $cause=$_.Exception.Message
        try {Move-StellarFolder $Outgoing $app $allowed}
        catch {throw ('Activation and automatic restoration stopped. Keep all copies. Prior folder  '+$Outgoing)}
        throw ('Previous copy restored. '+$cause)
    }
}
if ($TestActivationFailure -and !$FixtureId) {throw 'Invalid hosted fixture.'}
if ($FixtureId) {
    # Only the hosted synthetic test can request its own pair of pre-existing roots.
    if ($FixtureId -cnotmatch '\A[0-9a-f]{32}\z' -or $env:GITHUB_ACTIONS -cne 'true' -or !$env:RUNNER_TEMP) {
        throw 'Invalid hosted fixture.'
    }
    $fixture=[IO.Path]::Combine($env:RUNNER_TEMP,'StellarInstall-'+$FixtureId)
    $local=[IO.Path]::Combine($fixture,'Local')
    $programs=[IO.Path]::Combine($fixture,'Programs')
} else {
    $verify=[Environment+SpecialFolderOption]::DoNotVerify
    $local=[Environment]::GetFolderPath('LocalApplicationData',$verify)
    $programs=[Environment]::GetFolderPath('Programs',$verify)
}
Assert-StellarFolder $local
Assert-StellarFolder $programs
if ([IO.Path]::GetPathRoot($local) -ne [IO.Path]::GetPathRoot($programs) -or $local -eq $programs) {
    throw 'This folder layout needs portable mode. Keep your current setup.'
}
$appName='Stellar Desktop'
$menuName='Stellar'
$app=[IO.Path]::Combine($local,$appName)
$links=[IO.Path]::Combine($programs,$menuName)
$allowed=$package+$configs+@($receipt,$previous)
$token=[Guid]::NewGuid().ToString('N')
if ($Action -eq 'Uninstall') {
    $null=Get-StellarState $app
    # Retire the complete copy intact. Never delete files or touch the separate launcher state.
    $archive=[IO.Path]::Combine($local,'Stellar Desktop - removed '+$token)
    $oldLinks=[IO.Path]::Combine($archive,'Start menu')
    Move-StellarFolder $app $archive $allowed
    try { Move-StellarFolder $links $oldLinks $entries.Keys }
    catch { Move-StellarFolder $archive $app $allowed; throw }
    Write-Output 'Stellar shortcuts removed. Your app and saved preferences remain together here.'
    Write-Output $archive
    return
}
Assert-StellarFolder $PSScriptRoot
$updating=$Action -in 'PlanUpdate','Update'
$undoing=$Action -in 'PlanUndo','UndoUpdate'
$preferences=$PSScriptRoot
if ($updating -or $undoing) {
    if (Test-StellarEntry $PSScriptRoot $receipt) {throw 'Run update or undo from a separate, extracted Stellar package.'}
    if (!(Test-StellarEntry $local $appName) -or !(Test-StellarEntry $programs $menuName)) {
        throw 'No complete installation found. Keep any existing folders for review.'
    }
    $currentState=Get-StellarState $app
    if ($undoing) {
        if (!(Test-StellarEntry $app $previous)) {throw 'No previous version was recorded for this installation.'}
        $record=[IO.File]::ReadAllText([IO.Path]::Combine($app,$previous))
        # Only a hex identifier can select a sibling under this user's verified
        # local root. Never accept a directory path from a file or the caller.
        if ($record -cnotmatch '\A([0-9a-f]{32}) ') {throw 'Unknown previous version.'}
        $archiveId=$Matches[1]
        $prior=[IO.Path]::Combine($local,'Stellar Desktop - previous '+$archiveId)
        $priorState=Get-StellarState $prior
        if ($record -cne ($archiveId+' '+$priorState)) {throw 'The previous archive changed. Keep both copies for review.'}
        Write-Output ('Restore the app and settings saved in  '+$prior)
        if ($Action -eq 'PlanUndo') {Write-Output 'Review complete. Nothing written.';return}
        $backup=[IO.Path]::Combine($local,'Stellar Desktop - undone '+$token)
        Switch-StellarVersion $prior $priorState $backup $currentState
        Write-Output 'Previous Stellar version and settings restored. Later preferences remain in the archived copy.'
        return
    }
    $preferences=$app
    Write-Output 'Update keeps installed preferences and original Start shortcuts. Package preferences will be ignored.'
} elseif ((Test-StellarEntry $local $appName) -or (Test-StellarEntry $programs $menuName)) {
    throw 'A destination is already in use. Existing files were left alone. To review an update, run Install.cmd plan-update from the new package.'
}
$files=$package
foreach ($name in $configs) {
    if (Test-StellarEntry $preferences $name) {
        Write-Output ('Including local preferences from '+$name)
        $files+=@($name)
    }
}
foreach ($name in $package) {Assert-StellarFile ([IO.Path]::Combine($PSScriptRoot,$name))}
foreach ($name in $configs) {
    if ($name -in $files) {Assert-StellarFile ([IO.Path]::Combine($preferences,$name))}
}
Write-Output ('Stellar app folder  '+$app)
Write-Output ('Start menu folder   '+$links)
if ($Action -in 'Plan','PlanUpdate') {Write-Output 'Review complete. Nothing written.';return}

$stage=[IO.Path]::Combine($local,'Stellar app staging '+$token)
$shortcuts=[IO.Path]::Combine($local,'Stellar links staging '+$token)
$pending=@($stage)
if (!$updating) {$pending+=@($shortcuts)}
foreach ($path in $pending) {
    if (Test-StellarEntry $local ([IO.Path]::GetFileName($path))) {throw 'Staging folder already exists.'}
    [void][IO.Directory]::CreateDirectory($path)
    Assert-StellarFolder $path
}
foreach ($name in $files) {
    $from=[IO.Path]::Combine($PSScriptRoot,$name)
    if ($name -in $configs) {$from=[IO.Path]::Combine($preferences,$name)}
    $to=[IO.Path]::Combine($stage,$name)
    Assert-StellarFile $from
    [IO.File]::Copy($from,$to,$false)
    if ((Get-FileHash -LiteralPath $from).Hash -cne (Get-FileHash -LiteralPath $to).Hash) {
        throw 'A source file changed during installation. Retry from a trusted, complete copy.'
    }
}
if ($updating) {
    $backup=[IO.Path]::Combine($local,'Stellar Desktop - previous '+$token)
    Write-StellarMarker $stage $previous ($token+' '+$currentState)
    Write-StellarMarker $stage $receipt (Get-StellarReceipt $stage $links ($package+@($previous)))
    $newState=Get-StellarState $stage
    if ($newState.Substring(64) -cne $currentState.Substring(64)) {throw 'Preferences changed while copying. Close Stellar and retry.'}
    Switch-StellarVersion $stage $newState $backup $currentState
    Write-Output 'Stellar updated. Launch from the same Start menu shortcuts.'
    return
}
$shell=New-Object -ComObject WScript.Shell
try {
    foreach ($name in $entries.Keys) {
        $file=[IO.Path]::Combine($shortcuts,$name)
        if (Test-StellarEntry $shortcuts $name) {throw 'Shortcut already exists.'}
        $link=$shell.CreateShortcut($file)
        try {
            $link.TargetPath=[IO.Path]::Combine($app,$entries[$name])
            $link.WorkingDirectory=$app
            $link.Save()
        } finally {[void][Runtime.InteropServices.Marshal]::ReleaseComObject($link)}
    }
} finally {[void][Runtime.InteropServices.Marshal]::ReleaseComObject($shell)}
$data=Get-StellarReceipt $stage $shortcuts
Write-StellarMarker $stage $receipt $data
Move-StellarFolder $stage $app $allowed
try {Move-StellarFolder $shortcuts $links $entries.Keys}
catch {Move-StellarFolder $app $stage $allowed;throw}
Write-Output 'Installed. Open Stellar, Stellar Night or Stellar Launcher from Start.'
