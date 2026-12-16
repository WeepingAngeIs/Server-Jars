# Hosted, synthetic, ordinary windows only. No game targets or system settings.
$ErrorActionPreference = 'Stop'
if ($env:GITHUB_ACTIONS -ne 'true') { throw 'Use the isolated hosted job.' }
$project = Split-Path $PSScriptRoot
$stage = Join-Path $env:RUNNER_TEMP ('Stellar desktop ' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $stage | Out-Null
foreach ($item in 'Desktop.cmd','Desktop.ps1','Workspace.Types.ps1','Workspace.cs','Landscape.cs','Layout.cs','Pictures.cs','Frames.cs','Desktop.example.json') {
    Copy-Item -LiteralPath (Join-Path $project $item) -Destination $stage
}
$layout = Join-Path $stage 'Desktop.layout.json'
$example = Join-Path $stage 'Desktop.example.json'
$hash = (Get-FileHash -LiteralPath $example).Hash
. (Join-Path $stage 'Workspace.Types.ps1')
Write-Output ("Desktop graphics tier " + ([System.Windows.Media.RenderCapability]::Tier -shr 16))
function Find-StellarElement($node,$tag) {
    if ($node -is [System.Windows.Controls.Button] -and $node.Tag -ceq $tag -and $node.IsVisible) { return $node }
    $count = [System.Windows.Media.VisualTreeHelper]::GetChildrenCount($node)
    for ($i=0;$i -lt $count;$i++) {
        $found = Find-StellarElement ([System.Windows.Media.VisualTreeHelper]::GetChild($node,$i)) $tag
        if ($found) { return $found }
    }
}
function Invoke-StellarButton([string] $tag) {
    $window.UpdateLayout()
    $button=Find-StellarElement $window $tag
    if (!$button) { throw "Missing desktop control $tag" }
    $button.RaiseEvent([System.Windows.RoutedEventArgs]::new([System.Windows.Controls.Button]::ClickEvent))
    $window.UpdateLayout()
}
function Test-StellarPaint {
    $window.UpdateLayout()
    $width=[int]$window.Content.ActualWidth
    $height=[int]$window.Content.ActualHeight
    $bitmap=[Windows.Media.Imaging.RenderTargetBitmap]::new($width,$height,96,96,[Windows.Media.PixelFormats]::Pbgra32)
    $bitmap.Render($window.Content)
    $pixels=[byte[]]::new($width*$height*4)
    $bitmap.CopyPixels($pixels,$width*4,0)
    $palette=[Collections.Generic.HashSet[int]]::new()
    for($offset=0;$offset -lt $pixels.Length-4;$offset+=397*4) {
        [void]$palette.Add([BitConverter]::ToInt32($pixels,$offset))
    }
    if ($palette.Count -lt 100) { throw 'Rendered workspace appears empty.' }
    Write-Output "PASS rendered $width x $height with $($palette.Count) sampled colors"
}

$window=[Stellar.Workspace]::new($stage)
$window.Show()
$window.Dispatcher.Invoke([Action]{},[Windows.Threading.DispatcherPriority]::ApplicationIdle)
Test-StellarPaint
Invoke-StellarButton 'Start'
Test-StellarPaint
Invoke-StellarButton 'Pin Documents'
Invoke-StellarButton 'Space Play'
Invoke-StellarButton 'Explorer'
Test-StellarPaint
Invoke-StellarButton 'Folder Wallpapers'
Invoke-StellarButton 'Item Lilac'
Invoke-StellarButton 'View'
Invoke-StellarButton 'Folder Apps'
Invoke-StellarButton 'Item Playroom'
Invoke-StellarButton 'Task Manager'
$watch=[Diagnostics.Stopwatch]::StartNew()
$flags=[Reflection.BindingFlags]'Instance,NonPublic'
$history=$window.GetType().GetField('usage',$flags).GetValue($window)
while ($history.Count -lt 2 -and $watch.Elapsed.TotalSeconds -lt 8) {
    Start-Sleep -Milliseconds 100
    $window.Dispatcher.Invoke([Action]{},[Windows.Threading.DispatcherPriority]::ApplicationIdle)
}
if ($history.Count -lt 2 -or $window.GetType().GetField('allocations',$flags).GetValue($window).Count -lt 2) {
    throw 'Task Manager failed to sample its host.'
}
Write-Output 'PASS live CPU and private memory histories updated twice'
Test-StellarPaint
Invoke-StellarButton 'Manage Explorer'
Invoke-StellarButton 'Manage Explorer'
Invoke-StellarButton 'End preview App'
Invoke-StellarButton 'Minimize Task Manager'
Invoke-StellarButton 'Close Explorer'
Invoke-StellarButton 'Personalize'
foreach ($tag in 'Edge','Align','Density','Petals','First Play','Menu first') { Invoke-StellarButton $tag }
$move=$window.GetType().GetMethod('MoveIcon',$flags)
[void]$move.Invoke($window,[object[]]@('Library',([int]1)))
$window.Width=780
$window.Height=555
Test-StellarPaint
if (Test-Path -LiteralPath $layout) {throw 'Unrequested persistence.'}
Write-Output 'PASS menu, spaces, pin, Explorer folders and views, preview-only task controls and unsaved changes'
Invoke-StellarButton 'Save'
$saved=Get-Content -LiteralPath $layout -Raw | ConvertFrom-Json
if (!$saved.Top -or !$saved.Left -or !$saved.Compact -or !$saved.Still -or !$saved.MenuFirst -or
    $saved.First -ne 'Play' -or $saved.Theme -ne 2 -or $saved.Cells.'Play|Library' -ne 1 -or
    $saved.Cells.'Play|Playroom' -ne 0 -or $saved.Pins.Everyday -contains 'Documents') {throw 'Unexpected saved layout.'}
$window.Close()
$window=[Stellar.Workspace]::new($stage)
$window.Show()
$window.Dispatcher.Invoke([Action]{},[Windows.Threading.DispatcherPriority]::ApplicationIdle)
Invoke-StellarButton 'Pin Playroom'
Invoke-StellarButton 'Start Personalize'
Invoke-StellarButton 'Reset'
Invoke-StellarButton 'Cancel'
if (!(Test-Path -LiteralPath $layout)) { throw 'Cancellation deleted the layout.' }
Invoke-StellarButton 'Reset'
Invoke-StellarButton 'Reset'
Invoke-StellarButton 'Open Documents'
$window.Close()
if (Test-Path -LiteralPath $layout) {throw 'Reset failed.'}
Write-Output 'PASS grid swap, save, reopen with selected menu, cancel and reset'

function New-StellarPicture([int]$width,[int]$height,[byte]$shade) {
    $path = Join-Path $env:RUNNER_TEMP ('Stellar picture ' + [guid]::NewGuid().ToString('N') + '.png')
    $pixels=[byte[]]::new($width*$height*4)
    for($i=0;$i -lt $pixels.Length;$i+=4) { $pixels[$i]=$shade }
    $source=[Windows.Media.Imaging.BitmapSource]::Create($width,$height,96,96,[Windows.Media.PixelFormats]::Bgr32,$null,$pixels,($width*4))
    $encoder=[Windows.Media.Imaging.PngBitmapEncoder]::new()
    $encoder.Frames.Add([Windows.Media.Imaging.BitmapFrame]::Create($source))
    $stream=[IO.File]::Open($path,[IO.FileMode]::CreateNew)
    try { $encoder.Save($stream) } finally { $stream.Dispose() }
    return $path
}
function Invoke-StellarPictureItem([string]$panel,[string]$title) {
    $button=Find-StellarElement $window ('Picture '+$panel)
    $button.RaiseEvent([Windows.RoutedEventArgs]::new([Windows.Controls.Button]::ClickEvent))
    $menu=$button.ContextMenu
    if (!$menu.IsOpen) { throw "Closed $panel picture menu" }
    $item = $menu.Items | Where-Object { $_.Header -ceq $title }
    if (!$item) { throw "Missing $panel picture command $title" }
    $item.RaiseEvent([Windows.RoutedEventArgs]::new([Windows.Controls.MenuItem]::ClickEvent))
    $window.UpdateLayout()
}
function Assert-StellarPicture([string]$panel,[int]$width) {
    $window.UpdateLayout()
    $button=Find-StellarElement $window ('Picture '+$panel)
    if (!$button) { throw "Missing $panel picture button" }
    $image = $window.GetType().GetMethod('ImageFor',$flags).Invoke($window,[object[]]@($panel))
    if ([int]$image.PixelWidth -ne $width) { throw "Wrong $panel picture" }
}
$portrait=New-StellarPicture 16 24 240
$landscape=New-StellarPicture 32 20 150
$original=(Get-FileHash -LiteralPath $portrait).Hash
$window=[Stellar.Workspace]::new($stage)
$window.PreviewPicture($portrait)
$window.Show()
$window.Dispatcher.Invoke([Action]{},[Windows.Threading.DispatcherPriority]::ApplicationIdle)
Assert-StellarPicture 'Explorer' 16
Test-StellarPaint
Invoke-StellarButton 'Folder Apps'
$selectPicture=$window.GetType().GetMethod('SetPicture',$flags)
if (!$selectPicture.Invoke($window,[object[]]@('Explorer|Apps',$landscape.PSObject.BaseObject))) { throw 'Tab assignment failed.' }
Invoke-StellarPictureItem 'Explorer' 'Fit'
Assert-StellarPicture 'Explorer' 32
Invoke-StellarButton 'Folder Home'
Assert-StellarPicture 'Explorer' 16
Invoke-StellarButton 'Task Manager'
Assert-StellarPicture 'Task Manager' 16
Invoke-StellarPictureItem 'Task Manager' 'Portrait on left'
Invoke-StellarPictureItem 'Task Manager' 'Image strength   70%'
if ($selectPicture.Invoke($window,[object[]]@('Task Manager',$example.PSObject.BaseObject))) { throw 'Invalid picture accepted.' }
Assert-StellarPicture 'Task Manager' 16
Invoke-StellarButton 'Start'
Assert-StellarPicture 'Start' 16
Invoke-StellarButton 'Start Personalize'
Assert-StellarPicture 'Personalize' 16
Invoke-StellarPictureItem 'Personalize' 'Remove here'
Assert-StellarPicture 'Personalize' 0
Invoke-StellarButton 'Open Documents'
Assert-StellarPicture 'App' 16
Invoke-StellarPictureItem 'App' 'Fill'
if (Test-Path -LiteralPath $layout) { throw 'Pictures auto-saved.' }
Invoke-StellarPictureItem 'App' 'Save layout'
$saved=(Get-Content -LiteralPath $layout -Raw | ConvertFrom-Json).Pictures
if ($saved.'All menus'.File -ne $portrait -or $saved.'All menus'.Mode -ne 'Right' -or
    $saved.'Explorer|Apps'.Mode -ne 'Fit' -or $saved.'Explorer|Apps'.File -ne $landscape -or
    $saved.'Task Manager'.Mode -ne 'Left' -or $saved.'Task Manager'.Strength -ne 70 -or
    $saved.'App|Everyday|Documents'.Mode -ne 'Fill') { throw 'Wrong picture settings persisted.' }
$window.Close()
Write-Output 'PASS shared picture, individual Explorer tab, Task Manager, Start, Personalize, app card, invalid selection and explicit save'
if ((Get-FileHash -LiteralPath $portrait).Hash -ne $original) { throw 'Source picture changed.' }
$window=[Stellar.Workspace]::new($stage)
$window.Show()
Invoke-StellarButton 'Explorer'
Invoke-StellarButton 'Folder Apps'
Assert-StellarPicture 'Explorer' 32
Invoke-StellarPictureItem 'Explorer' 'Use on all Explorer tabs'
Invoke-StellarButton 'Folder Home'
Assert-StellarPicture 'Explorer' 32
Invoke-StellarButton 'Personalize'
Assert-StellarPicture 'Personalize' 0
Invoke-StellarPictureItem 'Personalize' 'Use default'
Assert-StellarPicture 'Personalize' 16
Invoke-StellarPictureItem 'Explorer' 'Use on all menus'
Assert-StellarPicture 'Personalize' 32
Invoke-StellarPictureItem 'Explorer' 'Clear shared image'
Assert-StellarPicture 'Personalize' 0
Remove-Item -LiteralPath $portrait,$landscape
$window.Close()
$window=[Stellar.Workspace]::new($stage)
$window.Show()
Invoke-StellarButton 'Explorer'
Assert-StellarPicture 'Explorer' 0
Invoke-StellarButton 'Personalize'
Invoke-StellarButton 'Reset'
Invoke-StellarButton 'Reset'
$window.Close()
if (Test-Path -LiteralPath $layout) { throw 'Picture reset failed.' }
Write-Output 'PASS picture reload, per-tab and global replacement, defaults, unlocked original, missing image fallback and reset'

function Get-StellarFrame([string] $name) {
    if ($name -in 'start','dock') {
        return $window.GetType().GetField($name,$flags).GetValue($window)
    }
    return $window.GetType().GetField('frames',$flags).GetValue($window)[$name]
}
function Assert-StellarFrame([string] $name,[bool] $black,[bool] $flowers) {
    $window.UpdateLayout()
    $frame=Get-StellarFrame $name
    if (!$frame.IsVisible -or (($frame.Background.Color -eq [Windows.Media.Colors]::Black) -ne $black)) {
        throw "Unexpected frame color or visibility on $name"
    }
    if (($frame.Child.Children.Count -eq 2) -ne $flowers) { throw "Unexpected trim on $name" }
    if (!$flowers) { return }
    $trim=$frame.Child.Children[1]
    $bounds=[Windows.Media.VisualTreeHelper]::GetDescendantBounds($trim)
    if ($trim.IsHitTestVisible -or $trim.Focusable -or $bounds.Left -ge 0 -or
        $bounds.Right -le $frame.ActualWidth -or $bounds.Bottom -le $frame.ActualHeight -or
        ($name -ne 'dock' -and $bounds.Top -ge 0)) { throw "Missing overhang or interactive trim on $name" }
    foreach($node in $trim,$frame.Child,$frame) {
        if ($node.ClipToBounds -or [Windows.Media.VisualTreeHelper]::GetClip($node)) { throw "Clipped trim on $name" }
    }
}
function Invoke-StellarBorder([string]$name,[string]$title) {
    $menu=(Get-StellarFrame $name).ContextMenu
    $item=$menu.Items | Where-Object { $_.Header -ceq $title }
    if (!$item) { throw "Missing border command $title" }
    $item.RaiseEvent([Windows.RoutedEventArgs]::new([Windows.Controls.MenuItem]::ClickEvent))
    $window.UpdateLayout()
}
function Measure-StellarRender([string]$mode) {
    $window.UpdateLayout()
    $w=[int]$window.Content.ActualWidth
    $h=[int]$window.Content.ActualHeight
    $bitmap=[Windows.Media.Imaging.RenderTargetBitmap]::new($w,$h,96,96,[Windows.Media.PixelFormats]::Pbgra32)
    $bitmap.Render($window.Content)
    $times=foreach ($i in 1..5) {
        $timer=[Diagnostics.Stopwatch]::StartNew()
        $bitmap.Render($window.Content)
        $timer.Stop()
        $timer.Elapsed.TotalMilliseconds
    }
    $median=[math]::Round(($times | Sort-Object)[2],1)
    Write-Output "PASS $mode $w x $h static WPF full render median of five $median ms"
}

$window=[Stellar.Workspace]::new($stage)
$window.PreviewFrame($true)
$window.Show()
$window.Dispatcher.Invoke([Action]{},[Windows.Threading.DispatcherPriority]::ApplicationIdle)
Assert-StellarFrame 'start' $true $true
Assert-StellarFrame 'dock' $true $true
Invoke-StellarButton 'Start Personalize'
Invoke-StellarButton 'Petals'
Assert-StellarFrame 'Personalize' $true $true
Measure-StellarRender 'Raised'
Invoke-StellarButton 'Depth'
Assert-StellarFrame 'Personalize' $true $true
Measure-StellarRender 'Flat'
Invoke-StellarButton 'Flowers'
Assert-StellarFrame 'Personalize' $true $false
Measure-StellarRender 'Plain'
Invoke-StellarButton 'Night switch'
Assert-StellarFrame 'Personalize' $true $false
Invoke-StellarButton 'Black'
Assert-StellarFrame 'dock' $false $false
Invoke-StellarButton 'Depth'
Invoke-StellarButton 'Dark'
Invoke-StellarButton 'Black'
Invoke-StellarButton 'Explorer'
Invoke-StellarButton 'Task Manager'
Invoke-StellarButton 'Open Documents'
foreach ($panel in 'Explorer','Task Manager','App','Personalize','dock') {
    Assert-StellarFrame $panel $true $true
}
Invoke-StellarBorder 'Explorer' 'Theme border'
Assert-StellarFrame 'Explorer' $false $true
Assert-StellarFrame 'Task Manager' $true $true
Invoke-StellarBorder 'dock' 'Theme border'
Assert-StellarFrame 'dock' $false $true
Invoke-StellarBorder 'dock' 'Match all borders'
Assert-StellarFrame 'dock' $true $true
Invoke-StellarButton 'Start'
Assert-StellarFrame 'start' $true $true
$window.Width=780
$window.Height=555
Test-StellarPaint
Assert-StellarFrame 'start' $true $true
Assert-StellarFrame 'Explorer' $false $true
if (Test-Path -LiteralPath $layout) {throw 'Frame preferences auto-saved.'}
Invoke-StellarBorder 'start' 'Save layout'
$saved=Get-Content -LiteralPath $layout -Raw | ConvertFrom-Json
if (!$saved.Night -or !$saved.Flowers -or !$saved.Raised -or !$saved.BlackBorders -or
    $saved.Borders.Explorer -ne $false) { throw 'Frame choices missing after save.' }
$window.Close()
$window=[Stellar.Workspace]::new($stage)
$window.Show()
Invoke-StellarButton 'Explorer'
Assert-StellarFrame 'Explorer' $false $true
Invoke-StellarBorder 'Explorer' 'Black border'
Assert-StellarFrame 'Explorer' $true $true
Invoke-StellarButton 'Personalize'
Invoke-StellarButton 'Reset'
Invoke-StellarButton 'Reset'
Assert-StellarFrame 'Explorer' $false $false
Assert-StellarFrame 'dock' $false $false
$window.Close()
if (Test-Path -LiteralPath $layout) {throw 'Frame reset failed.'}
Write-Output 'PASS overhanging noninteractive trim, compact size, night switch, black and themed overrides, save, reopen and reset'

$other='{"Format":"unrelated"}'
Set-Content -LiteralPath $layout -Value $other -NoNewline -Encoding ASCII
$window=[Stellar.Workspace]::new($stage)
$window.Show()
Invoke-StellarButton 'Personalize'
Invoke-StellarButton 'Save'
Invoke-StellarButton 'Reset'
Invoke-StellarButton 'Reset'
$window.Close()
if ((Get-Content $layout -Raw) -ne $other) {throw 'Unrecognized file overwritten.'}
Remove-Item -LiteralPath $layout
Write-Output 'PASS unrelated file kept intact'
$watch = [Diagnostics.Stopwatch]::StartNew()
$wrapper = Start-Process -FilePath $env:ComSpec -ArgumentList '/d','/c','Desktop.cmd' -WorkingDirectory $stage -WindowStyle Hidden -PassThru
$child = $null
while ($watch.Elapsed.TotalSeconds -lt 25 -and !$wrapper.HasExited) {
    if (!$child) {
        $owned = Get-CimInstance Win32_Process -Filter "ParentProcessId=$($wrapper.Id) AND Name='powershell.exe'"
        if ($owned -and $owned.CommandLine.Contains((Join-Path $stage 'Desktop.ps1'))) {
            $child = Get-Process -Id $owned.ProcessId
        }
    }
    if ($child) {
        $child.Refresh()
        if ($child.HasExited) { break }
        if ($child.MainWindowTitle -ceq 'Stellar Desktop') { break }
    }
    Start-Sleep -Milliseconds 50
}
$watch.Stop()
if (!$child -or $child.HasExited -or $child.MainWindowTitle -cne 'Stellar Desktop') {
    throw 'The noninteractive entry did not reach the expected form.'
}
$privateMiB = [math]::Round($child.PrivateMemorySize64 / 1MB,1)
Start-Sleep -Seconds 2
$child.Refresh()
$cpuStart = $child.TotalProcessorTime
$idle = [Diagnostics.Stopwatch]::StartNew()
Start-Sleep -Seconds 5
$child.Refresh()
$cpuMillis = [math]::Round(($child.TotalProcessorTime-$cpuStart).TotalMilliseconds)
$cpuPercent = [math]::Round(100*$cpuMillis/$idle.Elapsed.TotalMilliseconds/[Environment]::ProcessorCount,2)
$idleMiB = [math]::Round($child.PrivateMemorySize64 / 1MB,1)
Write-Output "PASS undisturbed 5s desktop sample: $cpuMillis CPU ms, $cpuPercent percent of host, $idleMiB MiB private"
Start-Sleep -Seconds 10
$child.Refresh()
$cpuStart = $child.TotalProcessorTime
$idle.Restart()
Start-Sleep -Seconds 5
$child.Refresh()
$restMillis = [math]::Round(($child.TotalProcessorTime-$cpuStart).TotalMilliseconds)
$restPercent = [math]::Round(100*$restMillis/$idle.Elapsed.TotalMilliseconds/[Environment]::ProcessorCount,2)
Write-Output "PASS later 5s desktop sample: $restMillis CPU ms, $restPercent percent of host"
if (!$child.CloseMainWindow() -or !$wrapper.WaitForExit(10000) -or $wrapper.ExitCode -ne 0) {
    throw 'Desktop did not exit cleanly.'
}

if ((Get-FileHash -LiteralPath $example).Hash -ne $hash -or (Get-ChildItem -LiteralPath $stage -Force).Count -ne 9) {
    throw 'Unexpected changes after clean desktop exit.'
}
Write-Output "PASS fresh Desktop.cmd to detected window $($watch.ElapsedMilliseconds) ms, shell private memory $privateMiB MiB, clean exit"
