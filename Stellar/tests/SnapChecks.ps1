# WPF only, with a synthetic desktop, portrait and layout in an isolated runner directory.
$ErrorActionPreference='Stop'
if ($env:GITHUB_ACTIONS -cne 'true' -or !$env:RUNNER_TEMP) {throw 'Use the hosted Windows fixture.'}
$src=Split-Path $PSScriptRoot
. (Join-Path $src 'Workspace.Types.ps1')
$root=Join-Path $env:RUNNER_TEMP ('Stellar placement '+[guid]::NewGuid().ToString('N'))
[void][IO.Directory]::CreateDirectory($root)
Copy-Item -LiteralPath (Join-Path $src 'Desktop.example.json') -Destination $root
$layout=Join-Path $root 'Desktop.layout.json'
$portrait=Join-Path $root 'Portrait.png'
$bitmap=[Windows.Media.Imaging.BitmapSource]::Create(16,24,96,96,[Windows.Media.PixelFormats]::Bgr32,$null,[byte[]]::new(16*24*4),64)
$encoder=[Windows.Media.Imaging.PngBitmapEncoder]::new()
$encoder.Frames.Add([Windows.Media.Imaging.BitmapFrame]::Create($bitmap))
$file=[IO.File]::Open($portrait,[IO.FileMode]::CreateNew)
try {$encoder.Save($file)} finally {$file.Dispose()}
$flags=[Reflection.BindingFlags]'Instance,NonPublic'
function Invoke-SnapMethod([string]$name,[object[]]$values=@()){
    [Stellar.Workspace].GetMethod($name,$flags).Invoke($w,$values)
}
function Update-SnapWindow{
    $w.Dispatcher.Invoke([Action]{},[Windows.Threading.DispatcherPriority]::ApplicationIdle)
    $w.UpdateLayout()
}
function Set-SnapViewport([bool]$wide){
    # The runner can clamp native window sizes to its virtual monitor.
    # Fit a wide logical desktop inside a small host, outside Stellar's own zoom.
    $w.Content.LayoutTransform=[Windows.Media.Transform]::Identity
    $w.Width=if($wide){780}else{620}
    $w.Height=if($wide){490}else{450}
    Update-SnapWindow
    if($wide){
        $scale=$w.Content.ActualWidth/1480.0
        $w.Content.LayoutTransform=[Windows.Media.ScaleTransform]::new($scale,$scale)
        Update-SnapWindow
        $area=Invoke-SnapMethod 'WorkArea'
        if($area.Width -lt 1390 -or $area.Width -gt 1410){throw "Unexpected wide viewport $area"}
    }
}
function Find-SnapTag($node,$tag){
    if(($node -is [Windows.Controls.Button] -or $node -is [Windows.Controls.Primitives.Thumb]) -and
        $node.Tag -ceq $tag -and $node.IsVisible){return $node}
    for($i=0;$i -lt [Windows.Media.VisualTreeHelper]::GetChildrenCount($node);$i++){
        $found=Find-SnapTag ([Windows.Media.VisualTreeHelper]::GetChild($node,$i)) $tag
        if($found){return $found}
    }
}
function Get-SnapControl([string]$tag){
    $item=Find-SnapTag $w $tag
    if(!$item){throw "Missing $tag"}
    return $item
}
function Invoke-SnapButton([string]$tag){
    (Get-SnapControl $tag).RaiseEvent([Windows.RoutedEventArgs]::new([Windows.Controls.Button]::ClickEvent))
    Update-SnapWindow
}
function Invoke-SnapCommand([string]$name,[string]$label,[switch]$Title){
    if($Title){
        $handle=Get-SnapControl "Move $name"
        $menu=$handle.ContextMenu
        $menu.PlacementTarget=$handle
        $menu.IsOpen=$true
    }else{
        $button=Get-SnapControl "Window menu $name"
        $button.RaiseEvent([Windows.RoutedEventArgs]::new([Windows.Controls.Button]::ClickEvent))
        $menu=$button.ContextMenu
    }
    Update-SnapWindow
    if(!$menu.IsOpen){throw 'Window menu did not open'}
    $entry=$menu.Items | Where-Object {$_ -is [Windows.Controls.MenuItem] -and $_.Header.StartsWith($label)}
    if(!$entry){throw "No window command $label"}
    $entry.RaiseEvent([Windows.RoutedEventArgs]::new([Windows.Controls.MenuItem]::ClickEvent))
    Update-SnapWindow
}
function Send-SnapKey([string]$key,[string]$mods='Control+Shift'){
    if(!(Invoke-SnapMethod 'Shortcut' @([Windows.Input.Key]$key,[Windows.Input.ModifierKeys]$mods))){
        throw "Unrecognized window shortcut $mods $key"
    }
    Update-SnapWindow
}
function Get-SnapBox([string]$name){Invoke-SnapMethod 'CurrentBox' @($name)}
function Assert-SnapPair{
    $a=Get-SnapBox 'Explorer'
    $b=Get-SnapBox 'Task Manager'
    $area=Invoke-SnapMethod 'WorkArea'
    if ($a.Left -ne $area.Left -or $b.Right -ne $area.Right -or $b.Left-$a.Right -lt 80 -or
        $a.Width -ne $b.Width -or $a.Height -ne $area.Height -or $b.Height -ne $area.Height){
        throw 'Two floral windows must fit with a clear gutter'
    }
    foreach($tag in 'Move Explorer','Move Task Manager','Close Explorer','Close Task Manager','Picture Explorer'){
        $control=Get-SnapControl $tag
        $point=$control.TranslatePoint([Windows.Point]::new($control.ActualWidth/2,$control.ActualHeight/2),$w)
        $hit=$w.InputHitTest($point)
        if(!$hit -or ($hit -ne $control -and !$control.IsAncestorOf($hit))){throw "Blocked $tag"}
    }
}
$w=[Stellar.Workspace]::new($root)
try {
    $w.PreviewPicture($portrait)
    $w.PreviewFrame($true)
    $w.Show();Update-SnapWindow
    Set-SnapViewport $true
    Invoke-SnapButton 'Start Explorer'
    Invoke-SnapMethod 'Nudge' @('Explorer','Move',24.0,-19.0)
    Update-SnapWindow
    $floating=Get-SnapBox 'Explorer'
    Invoke-SnapCommand 'Explorer' 'Snap left'
    $left=Get-SnapBox 'Explorer'
    Send-SnapKey 'Right'
    if((Get-SnapBox 'Explorer').Left -le $left.Left){throw "Side switch failed from $left to $(Get-SnapBox 'Explorer')"}
    Send-SnapKey 'Down'
    if((Get-SnapBox 'Explorer') -ne $floating){throw 'Lost the floating rectangle'}
    Send-SnapKey 'Left'
    Send-SnapKey 'Up'
    if((Get-SnapBox 'Explorer') -ne (Invoke-SnapMethod 'WorkArea')){throw 'Maximize failed'}
    Send-SnapKey 'Down'
    if((Get-SnapBox 'Explorer') -ne $left){throw 'Maximize lost the split'}
    Invoke-SnapButton 'Task Manager'
    Invoke-SnapCommand 'Task Manager' 'Snap right' -Title
    Assert-SnapPair
    Send-SnapKey 'Tab' 'Control'
    if((Invoke-SnapMethod 'FrontWindow') -ne 'Explorer'){throw 'Window switch failed'}
    Send-SnapKey 'Tab'
    if((Invoke-SnapMethod 'FrontWindow') -ne 'Task Manager'){throw 'Reverse switch failed'}
    Invoke-SnapButton 'Minimize Task Manager'
    Invoke-SnapCommand 'Explorer' 'Reopen Task Manager' -Title
    Assert-SnapPair
    Write-Output 'PASS internal split, title menu, keyboard, restore, minimize, navigation and floral hit targets'

    Set-SnapViewport $false
    $small=Invoke-SnapMethod 'WorkArea'
    if((Get-SnapBox 'Explorer') -ne $small -or (Get-SnapBox 'Task Manager') -ne $small){throw 'Compact fallback'}
    Set-SnapViewport $true
    Assert-SnapPair
    Invoke-SnapMethod 'ChangeScale' @(150);Update-SnapWindow
    if((Get-SnapBox 'Explorer') -ne (Invoke-SnapMethod 'WorkArea')){throw 'High zoom fallback'}
    Invoke-SnapMethod 'ChangeScale' @(100);Update-SnapWindow
    Assert-SnapPair
    if(Test-Path -LiteralPath $layout){throw 'Layout was written without Save'}
    Invoke-SnapMethod 'Persist' @($false)
    $saved=Get-Content -LiteralPath $layout -Raw | ConvertFrom-Json
    if($saved.Windows.Explorer.SnapSide -ne -1 -or $saved.Windows.'Task Manager'.SnapSide -ne 1){throw 'Missing split preferences'}
} finally {$w.Close()}
$w=[Stellar.Workspace]::new($root)
try {
    $w.Show();Update-SnapWindow
    Set-SnapViewport $true
    Invoke-SnapButton 'Explorer'
    Invoke-SnapButton 'Task Manager'
    Assert-SnapPair
    Invoke-SnapCommand 'Explorer' 'Restore' -Title
    if((Get-SnapBox 'Explorer') -ne $floating){throw 'Saved split lost previous bounds'}
    Write-Output 'PASS temporary compact and zoom fallback, portrait resize, explicit save, reopen and exact restore'
} finally {$w.Close()}
