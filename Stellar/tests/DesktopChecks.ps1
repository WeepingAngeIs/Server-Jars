# Hosted, synthetic, ordinary windows only. No game targets or system settings.
$ErrorActionPreference = 'Stop'
if ($env:GITHUB_ACTIONS -ne 'true') { throw 'Use the isolated hosted job.' }
$project = Split-Path $PSScriptRoot
$stage = Join-Path $env:RUNNER_TEMP ('Stellar desktop ' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $stage | Out-Null
foreach ($item in 'Desktop.cmd','Desktop.ps1','Workspace.Types.ps1','Workspace.cs','Landscape.cs','Layout.cs','Pictures.cs','Frames.cs','Interaction.cs','Basics.cs','Desktop.example.json','Monitor.cs','Play.cs','Session.cs','Desktop.cs','Storage.cs','GameRoom.cs','Thermal.cs','Gear.cs') {
    Copy-Item -LiteralPath (Join-Path $project $item) -Destination $stage
}
$layout = Join-Path $stage 'Desktop.layout.json'
$example = Join-Path $stage 'Desktop.example.json'
$hash = (Get-FileHash -LiteralPath $example).Hash
. (Join-Path $stage 'Workspace.Types.ps1')
Write-Output ("Desktop graphics tier " + ([System.Windows.Media.RenderCapability]::Tier -shr 16))
function Find-StellarElement($node,$tag) {
    if (($node -is [System.Windows.Controls.Button] -or $node -is [Windows.Controls.Primitives.Thumb]) -and
        $node.Tag -ceq $tag -and $node.IsVisible) { return $node }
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
    if (($frame.Child.Children.Count -ge 2 -and $frame.Child.Children[1].GetType().Name -eq 'FloralTrim') -ne $flowers) { throw "Unexpected trim on $name" }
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

function Invoke-StellarDrag([string]$tag,[double]$dx,[double]$dy) {
    $window.UpdateLayout()
    $handle=Find-StellarElement $window $tag
    if (!$handle) { throw "Missing drag handle $tag" }
    $center=$handle.TranslatePoint([Windows.Point]::new($handle.ActualWidth/2,$handle.ActualHeight/2),$window)
    $hit=$window.InputHitTest($center)
    if (!$hit -or ($hit -ne $handle -and !$handle.IsAncestorOf($hit))) { throw "Obstructed handle $tag" }
    $delta=[Windows.Controls.Primitives.DragDeltaEventArgs]::new($dx,$dy)
    $delta.RoutedEvent=[Windows.Controls.Primitives.Thumb]::DragDeltaEvent
    $handle.RaiseEvent($delta)
    $window.UpdateLayout()
}
function Get-StellarBox([string]$name) {
    $window.GetType().GetMethod('CurrentBox',$flags).Invoke($window,[object[]]@($name))
}
function Invoke-StellarDesktopCommand([string]$label,[switch]$view) {
    $scene=$window.GetType().GetField('scene',$flags).GetValue($window)
    $eventArgs=[Windows.Input.MouseButtonEventArgs]::new([Windows.Input.Mouse]::PrimaryDevice,0,[Windows.Input.MouseButton]::Right)
    $eventArgs.RoutedEvent=[Windows.UIElement]::MouseRightButtonUpEvent
    $scene.RaiseEvent($eventArgs)
    $menu=$window.GetType().GetField('desktopMenu',$flags).GetValue($window)
    if (!$menu.IsOpen) { throw 'Blank desktop did not show a context menu.' }
    $items=$menu.Items
    if ($view) {
        $parent=$items | Where-Object { $_.Header -ceq 'View' }
        $parent.IsSubmenuOpen=$true
        $window.Dispatcher.Invoke([Action]{},[Windows.Threading.DispatcherPriority]::ApplicationIdle)
        if (!$parent.IsSubmenuOpen) {throw 'View submenu did not open.'}
        $items=$parent.Items
    }
    $item=$items | Where-Object { $_.Header -ceq $label }
    if (!$item) { throw "Missing desktop command $label" }
    $item.RaiseEvent([Windows.RoutedEventArgs]::new([Windows.Controls.MenuItem]::ClickEvent))
    $window.UpdateLayout()
}
$window=[Stellar.Workspace]::new($stage)
$window.PreviewFrame($true)
$window.Show()
$window.Dispatcher.Invoke([Action]{},[Windows.Threading.DispatcherPriority]::ApplicationIdle)
$initial=Get-StellarBox 'Start'
Invoke-StellarDrag 'Move Start' 36 0
Invoke-StellarDrag 'Resize Start E' 38 0
$startBox=Get-StellarBox 'Start'
if ($startBox.X -le $initial.X -or $startBox.Width -le $initial.Width) { throw 'Start did not move and resize.' }
Invoke-StellarButton 'Maximize Start'
Invoke-StellarButton 'Restore Start'
if ((Get-StellarBox 'Start') -ne $startBox) {throw 'Incorrect Start restore bounds.'}
Invoke-StellarButton 'Minimize Start'
Invoke-StellarButton 'Explorer'
$before=Get-StellarBox 'Explorer'
Invoke-StellarDrag 'Move Explorer' 12 8
if ((Get-StellarBox 'Explorer').X -ne $before.X+12) {throw 'Title drag failed.'}
foreach($edge in 'N','S','E','W','NE','NW','SE','SW') {
    $before=Get-StellarBox 'Explorer'
    $dx=if ($edge.Contains('E')) {-6} else {6}
    $dy=if ($edge.Contains('S')) {-6} else {6}
    Invoke-StellarDrag "Resize Explorer $edge" $dx $dy
    $after=Get-StellarBox 'Explorer'
    if (($edge -match '[EW]' -and $after.Width -ne $before.Width-6) -or
        ($edge -match '[NS]' -and $after.Height -ne $before.Height-6)) { throw "Resize failed $edge" }
}
$normal=Get-StellarBox 'Explorer'
Assert-StellarFrame 'Explorer' $true $true
Invoke-StellarButton 'Maximize Explorer'
$max=Get-StellarBox 'Explorer'
if ($max.Width -le $normal.Width -or $max.Height -le $normal.Height) { throw 'Maximize failed.' }
Invoke-StellarButton 'Minimize Explorer'
if ((Get-StellarFrame 'Explorer').IsVisible) { throw 'Minimize failed.' }
Invoke-StellarButton 'Explorer'
if ((Get-StellarBox 'Explorer') -ne $max) { throw 'Taskbar failed to restore maximized panel.' }
Invoke-StellarButton 'Restore Explorer'
if ((Get-StellarBox 'Explorer') -ne $normal) { throw 'Incorrect restored bounds.' }
Invoke-StellarButton 'Close Explorer'
foreach ($name in 'Task Manager','Personalize','App') {
    if ($name -eq 'App') {Invoke-StellarButton 'Open Documents'} else {Invoke-StellarButton $name}
    Invoke-StellarButton "Maximize $name"
    Invoke-StellarButton "Restore $name"
    Invoke-StellarButton "Close $name"
}
Write-Output 'PASS WPF title and eight resize handle hit tests, Start move and resize, maximize, minimize, taskbar and restore'
$sizes=foreach ($size in 'Small','Medium','Large') {
    Invoke-StellarDesktopCommand "$size icons" -view
    (Find-StellarElement $window 'Open Documents').Content.Children[0].Width
}
if (!($sizes[0] -lt $sizes[1] -and $sizes[1] -lt $sizes[2])) {throw 'Icon size commands did not resize tiles.'}
$tiles=$window.GetType().GetField('icons',$flags).GetValue($window)
$drop=$window.GetType().GetMethod('DropIcon',$flags)
$prefs=$window.GetType().GetField('prefs',$flags).GetValue($window)
Invoke-StellarDesktopCommand 'Align to grid' -view
[void]$drop.Invoke($window,[object[]]@('Documents',($tiles.ActualWidth*.91),($tiles.ActualHeight*.88)))
if (!$prefs.Free -or $prefs.Positions['Everyday|Documents'].X -lt .9) {throw 'Free placement failed.'}
Invoke-StellarDesktopCommand 'Align to grid' -view
[void]$drop.Invoke($window,[object[]]@('Documents',($tiles.ActualWidth*.94),($tiles.ActualHeight*.62)))
if ($prefs.Free -or $prefs.Positions.Count -ne 0 -or $prefs.Cells['Everyday|Documents'] -ne 22) {throw 'Free grid cell drop failed.'}
$newCatalog=Get-Content -LiteralPath $example -Raw | ConvertFrom-Json
$newCatalog.Profiles[0].Apps[1].Label='New tile'
$catalogFile=Join-Path $stage 'Desktop.local.json'
$newCatalog | ConvertTo-Json -Depth 8 | Set-Content -LiteralPath $catalogFile -Encoding UTF8
Invoke-StellarDesktopCommand 'Refresh'
if (!(Find-StellarElement $window 'Open New tile') -or (Find-StellarElement $window 'Open Pictures') -or
    $prefs.Cells['Everyday|Documents'] -ne 22 -or !$prefs.Large) {throw 'Shortcut refresh lost layout.'}
Set-Content -LiteralPath $catalogFile -Value 'invalid' -Encoding ASCII
Invoke-StellarDesktopCommand 'Refresh'
if (!(Find-StellarElement $window 'Open New tile')) {throw 'Bad shortcut list replaced working view.'}
if (Test-Path -LiteralPath $layout) {throw 'Geometry or refresh saved without request.'}
Invoke-StellarDesktopCommand 'Save layout'
$window.Close()
Remove-Item -LiteralPath $catalogFile
$window=[Stellar.Workspace]::new($stage)
$window.Show()
Invoke-StellarButton 'Explorer'
$prefs=$window.GetType().GetField('prefs',$flags).GetValue($window)
if ((Get-StellarBox 'Explorer') -ne $normal -or $prefs.Cells['Everyday|Documents'] -ne 22 -or !$prefs.Large) {
    throw 'Layout failed to survive reopening with an updated catalog.'
}
$window.Width=780
$window.Height=555
$window.UpdateLayout()
Invoke-StellarDrag 'Move Explorer' 4000 4000
$clamped=Get-StellarBox 'Explorer'
$canvas=$window.GetType().GetField('windows',$flags).GetValue($window)
if ($clamped.X -lt 40 -or $clamped.Y -lt 40 -or $clamped.Right -gt $canvas.ActualWidth-39 -or
    $clamped.Bottom -gt $canvas.ActualHeight-39) { throw 'Frame not kept within desktop.' }
Invoke-StellarButton 'Personalize'
Invoke-StellarButton 'Reset'
Invoke-StellarButton 'Reset'
$window.Close()
if (Test-Path -LiteralPath $layout) {throw 'Interaction reset failed.'}
Write-Output 'PASS blank desktop View submenu, three sizes, alignment, free and cell drops, refresh, invalid catalog, saved bounds and compact clamp'

function Find-StellarScroller($node) {
    if ($node -is [Windows.Controls.ScrollViewer]) { return $node }
    $count=[Windows.Media.VisualTreeHelper]::GetChildrenCount($node)
    for($i=0;$i -lt $count;$i++) {
        $result=Find-StellarScroller ([Windows.Media.VisualTreeHelper]::GetChild($node,$i))
        if ($result) {return $result}
    }
}
$window=[Stellar.Workspace]::new($stage)
$window.PreviewFrame($true)
$window.Show()
$window.Dispatcher.Invoke([Action]{},[Windows.Threading.DispatcherPriority]::ApplicationIdle)
Invoke-StellarButton 'Start Personalize'
Invoke-StellarDrag 'Resize Personalize S' 0 -195
foreach ($mode in 'Night','Day') {
    if ($mode -eq 'Day') {Invoke-StellarButton 'Night switch'}
    $viewer=Find-StellarScroller (Get-StellarFrame 'Personalize')
    $bar=$viewer.Template.FindName('PART_VerticalScrollBar',$viewer)
    $track=$bar.Template.FindName('PART_Track',$bar)
    $down=$bar.Template.FindName('Down',$bar)
    $up=$bar.Template.FindName('Up',$bar)
    if (!$bar.IsVisible -or !$track.Thumb.IsVisible -or !$down -or !$up -or
        !$track.Thumb.Template.FindName('Charm',$track.Thumb)) {throw 'Missing floral scrollbar.'}
    $nightRail=$viewer.Resources['RailTint'].Color.R -lt 90
    if ($nightRail -ne ($mode -eq 'Night')) {throw 'Wrong rail palette.'}
    $down.Command.Execute($null,$down)
    $window.UpdateLayout()
    if ($viewer.VerticalOffset -le 0) {throw 'Down arrow failed.'}
    $up.Command.Execute($null,$up)
    $window.UpdateLayout()
    if ($viewer.VerticalOffset -ne 0) {throw 'Up arrow failed.'}
    $wheel=[Windows.Input.MouseWheelEventArgs]::new([Windows.Input.Mouse]::PrimaryDevice,0,-120)
    $wheel.RoutedEvent=[Windows.UIElement]::MouseWheelEvent
    $viewer.RaiseEvent($wheel)
    $window.UpdateLayout()
    if ($viewer.VerticalOffset -le 0) {throw 'Wheel failed.'}
    $viewer.ScrollToBottom()
    $window.UpdateLayout()
    if ($bar.Value -ne $bar.Maximum -or $viewer.VerticalOffset -ne $viewer.ScrollableHeight) {throw 'Scroll range mismatch.'}
    Write-Output "PASS $mode floral scroll thumb, arrow commands, wheel and end of range"
}
Invoke-StellarButton 'Maximize Personalize'
if ((Find-StellarScroller (Get-StellarFrame 'Personalize')).ComputedVerticalScrollBarVisibility -eq 'Visible') {
    throw 'Unnecessary scrollbar after maximize.'
}
$window.Close()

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

if ((Get-FileHash -LiteralPath $example).Hash -ne $hash -or (Get-ChildItem -LiteralPath $stage -Force).Count -ne 19) {
    throw 'Unexpected changes after clean desktop exit.'
}
Write-Output "PASS fresh Desktop.cmd to detected window $($watch.ElapsedMilliseconds) ms, shell private memory $privateMiB MiB, clean exit"
