#requires -Version 5.1
[CmdletBinding()]
param(
    [ValidateSet('Plan','Files','Install','Uninstall')]
    [string] $Action='Plan',
    [string] $FixtureId=''
)
$ErrorActionPreference='Stop'
Set-StrictMode -Version Latest
# This list is also the packaging contract. Never enumerate the source tree for deployment.
$package=@(
    'Install.cmd','Uninstall.cmd','Install.ps1','Install.md','README.md','Benchmarks.md',
    'Desktop.cmd','Night.cmd','Desktop.ps1','Desktop.example.json','Workspace.Types.ps1',
    'Workspace.cs','Basics.cs','Frames.cs','Interaction.cs','Landscape.cs','Layout.cs',
    'Monitor.cs','Pictures.cs','Play.cs',
    'Open.cmd','Stellar.ps1','example.json','Session.cs','Storage.cs','Desktop.cs'
)
if ($Action -eq 'Files') { $package; return }
if ($PSVersionTable.PSEdition -ne 'Desktop') { throw 'Use Install.cmd with Windows PowerShell 5.1.' }
$configs=@('Desktop.local.json','Desktop.layout.json','Local.json')
$receipt='Stellar.install.txt'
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
function Get-StellarReceipt([string]$AppPath,[string]$LinksPath) {
    # Rebuild from fixed names. Never use paths or instructions supplied by a receipt.
    $lines=@('Stellar.Desktop/1')
    foreach ($root in $AppPath,$LinksPath) {
        $names=if ($root -eq $AppPath) {$package} else {$entries.Keys}
        foreach ($name in $names) {
            $file=[IO.Path]::Combine($root,$name)
            Assert-StellarFile $file
            $lines+=((Get-FileHash -Algorithm SHA256 -LiteralPath $file).Hash+'  '+$name)
        }
    }
    return $lines -join [Environment]::NewLine
}
function Move-StellarFolder([string]$From,[string]$To,[string[]]$Allowed) {
    Assert-StellarContents $From $Allowed
    $parent=[IO.Path]::GetDirectoryName($To)
    Assert-StellarFolder $parent
    if (Test-StellarEntry $parent ([IO.Path]::GetFileName($To))) {throw 'Destination is occupied. No overwrite.'}
    [IO.Directory]::Move($From,$To)
}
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
$allowed=$package+$configs+@($receipt)
$token=[Guid]::NewGuid().ToString('N')
if ($Action -eq 'Uninstall') {
    Assert-StellarContents $app $allowed
    Assert-StellarContents $links $entries.Keys
    $marker=[IO.Path]::Combine($app,$receipt)
    Assert-StellarFile $marker
    if ([IO.File]::ReadAllText($marker) -cne (Get-StellarReceipt $app $links)) {
        throw 'The installation or its shortcuts changed. Nothing was moved.'
    }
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
if ((Test-StellarEntry $local $appName) -or (Test-StellarEntry $programs $menuName)) {
    throw 'A destination is already in use. Existing files were left alone. Use the portable copy or uninstall the previous copy first.'
}
$files=$package
foreach ($name in $configs) {
    if (Test-StellarEntry $PSScriptRoot $name) {
        Write-Output ('Including local preferences from '+$name)
        $files+=@($name)
    }
}
foreach ($name in $files) {Assert-StellarFile ([IO.Path]::Combine($PSScriptRoot,$name))}
Write-Output ('Stellar app folder  '+$app)
Write-Output ('Start menu folder   '+$links)
if ($Action -eq 'Plan') {Write-Output 'Review complete. Nothing written.';return}

$stage=[IO.Path]::Combine($local,'Stellar app staging '+$token)
$shortcuts=[IO.Path]::Combine($local,'Stellar links staging '+$token)
foreach ($path in $stage,$shortcuts) {
    if (Test-StellarEntry $local ([IO.Path]::GetFileName($path))) {throw 'Staging folder already exists.'}
    [void][IO.Directory]::CreateDirectory($path)
    Assert-StellarFolder $path
}
foreach ($name in $files) {
    $from=[IO.Path]::Combine($PSScriptRoot,$name)
    $to=[IO.Path]::Combine($stage,$name)
    Assert-StellarFile $from
    [IO.File]::Copy($from,$to,$false)
    if ((Get-FileHash -LiteralPath $from).Hash -cne (Get-FileHash -LiteralPath $to).Hash) {
        throw 'A source file changed during installation. Retry from a trusted, complete copy.'
    }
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
$stream=[IO.File]::Open([IO.Path]::Combine($stage,$receipt),[IO.FileMode]::CreateNew,[IO.FileAccess]::Write)
try {
    $bytes=[Text.Encoding]::UTF8.GetBytes($data)
    $stream.Write($bytes,0,$bytes.Length)
} finally {$stream.Dispose()}
Move-StellarFolder $stage $app $allowed
try {Move-StellarFolder $shortcuts $links $entries.Keys}
catch {Move-StellarFolder $app $stage $allowed;throw}
Write-Output 'Installed. Open Stellar, Stellar Night or Stellar Launcher from Start.'
