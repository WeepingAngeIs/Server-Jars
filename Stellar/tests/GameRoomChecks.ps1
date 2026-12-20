# Synthetic local catalogs only. Capture every launch and settings request.
$ErrorActionPreference='Stop'
if ($env:GITHUB_ACTIONS -cne 'true' -or !$env:RUNNER_TEMP){throw 'Use the hosted Windows fixture.'}
$source=Split-Path $PSScriptRoot
. (Join-Path $source 'Workspace.Types.ps1')
$dir=Join-Path $env:RUNNER_TEMP ('Stellar shelf '+[guid]::NewGuid().ToString('N'))
[void][IO.Directory]::CreateDirectory($dir)
$shortcut=Join-Path $dir 'Sample.lnk'
[IO.File]::WriteAllText($shortcut,'fixture')
$layout=Join-Path $dir 'Desktop.layout.json'
$catalog=Join-Path $dir 'Desktop.local.json'
$routes=Join-Path $dir 'Local.json'
@{Profiles=@(@{Name='One';Apps=@(@{Label='Demo'})},@{Name='Two';Apps=@(@{Label='Demo'},@{Label='Test'},@{Label='Other'})})} |
    ConvertTo-Json -Depth 8 | Set-Content -LiteralPath $catalog -Encoding UTF8
@{Profiles=@(@{Name='One';Color='#57D9BD';Apps=@(@{Label='Demo';Target=$shortcut})},
    @{Name='Two';Color='#AB56CD';Apps=@(@{Label='Demo';Target=(Join-Path $dir 'Missing.exe')},@{Label='Test';Target='steam://rungameid/2'})});Compress=@()} |
    ConvertTo-Json -Depth 8 | Set-Content -LiteralPath $routes -Encoding UTF8
$photo=Join-Path $dir 'Photo.png'
$b=[Windows.Media.Imaging.BitmapSource]::Create(20,25,96,96,[Windows.Media.PixelFormats]::Bgr32,$null,[byte[]]::new(2000),80)
$enc=[Windows.Media.Imaging.PngBitmapEncoder]::new()
$enc.Frames.Add([Windows.Media.Imaging.BitmapFrame]::Create($b))
$stream=[IO.File]::Create($photo)
try {$enc.Save($stream)}finally{$stream.Dispose()}
$flags=[Reflection.BindingFlags]'Instance,NonPublic'
function Invoke-RoomMethod([string]$name,[object[]]$values=@()){
    $w.GetType().GetMethod($name,$flags).Invoke($w,$values)
}
function Find-RoomTag($node,[string]$tag){
    if($node -is [Windows.FrameworkElement] -and $node.Tag -ceq $tag -and $node.IsVisible){return $node}
    for($i=0;$i -lt [Windows.Media.VisualTreeHelper]::GetChildrenCount($node);$i++){
        $found=Find-RoomTag ([Windows.Media.VisualTreeHelper]::GetChild($node,$i)) $tag
        if($found){return $found}
    }
}
function Press-Room([string]$tag){
    $w.UpdateLayout()
    $btn=Find-RoomTag $w $tag
    if(!$btn -or !$btn.IsEnabled){throw "Missing $tag"}
    $btn.RaiseEvent([Windows.RoutedEventArgs]::new([Windows.Controls.Button]::ClickEvent))
    $w.UpdateLayout()
}
function Send-RoomKey([string]$key,[string]$mods='Control'){
    $modifier=if($mods -eq 'None'){[Windows.Input.ModifierKeys]::None}else{[Windows.Input.ModifierKeys]$mods}
    if(!(Invoke-RoomMethod 'Shortcut' @([Windows.Input.Key]$key,$modifier))){throw "Unhandled key $key"}
    $w.UpdateLayout()
}
function New-RoomFixture {
    $window=[Stellar.Workspace]::new($dir)
    $window.GetType().GetField('playRequest',$flags).SetValue($window,[Action[Diagnostics.ProcessStartInfo]]{param($x) $script:requests++})
    $window.GetType().GetField('send',$flags).SetValue($window,[Func[string,bool]]{param($x) $script:last=$x;return $true})
    return $window
}
$script:requests=0;$script:last=''
$w=New-RoomFixture
try {
    $w.PreviewPicture($photo);$w.PreviewFrame($true);$w.Show();$w.UpdateLayout()
    Press-Room 'Start Game Room'
    Press-Room 'Favorite One|Demo'
    Press-Room 'Shelf Two'
    Press-Room 'Favorite Two|Demo'
    Press-Room 'Favorite Two|Test'
    Press-Room 'Room Before play'
    Press-Room 'Check links'
    if((Find-RoomTag $w 'Checked Two|Demo').Text -notlike '*File unavailable' -or
       (Find-RoomTag $w 'Checked Two|Test').Text -notlike '*unverified' -or
       (Find-RoomTag $w 'Checked Two|Other').Text -notlike '*No manual app route'){throw 'Link report overstated availability'}
    Press-Room 'Shelf One'
    Press-Room 'Check links'
    if((Find-RoomTag $w 'Checked One|Demo').Text -notlike '*Shortcut file found' -or $last -or $requests){throw 'Unexpected launch or shortcut claim'}
    foreach($route in @(@('Game Mode','gaming-gamemode'),@('Graphics','display-advancedgraphics'),@('Volume mixer','apps-volume'))){
        Press-Room ('Windows '+$route[0])
        if($last -ne ('ms-settings:'+$route[1])){throw 'Incorrect Windows request'}
    }
    Send-RoomKey 'F1' 'None'
    if(!(Find-RoomTag $w 'Room Shortcuts')){throw 'Help unavailable'}
    Send-RoomKey 'G'
    Press-Room 'Shelf |'
    if(!(Find-RoomTag $w 'Shelf card One|Demo') -or !(Find-RoomTag $w 'Shelf card Two|Demo')){throw 'Profile names collided'}
    Press-Room 'Favorite Two|Demo'
    if(Find-RoomTag $w 'Shelf card Two|Demo'){throw 'Favorite survived removal'}
    if(!(Invoke-RoomMethod 'ImageFor' @('Game Room'))){throw 'Missing shared picture'}
    Send-RoomKey 'H' 'Control+Shift'
    if((Invoke-RoomMethod 'ImageFor' @('Game Room')) -or (Test-Path -LiteralPath $layout)){throw 'Picture toggle or auto-save'}
    Press-Room 'Save favorites'
    Press-Room 'Shelf card Two|Test'
    Press-Room 'Launch'
    if($requests -ne 1){throw 'Expected one captured request'}
    Write-Output 'PASS Game Room favorites, link checks, settings, help, temporary picture hiding and one explicit handoff'
} finally {$w.Close()}
$w=New-RoomFixture
try{
    $w.Show();$w.UpdateLayout()
    Send-RoomKey 'G'
    if(!(Invoke-RoomMethod 'ImageFor' @('Game Room'))){throw 'Pictures should reappear in a new session'}
    Press-Room 'Shelf |'
    if(!(Find-RoomTag $w 'Shelf card One|Demo') -or !(Find-RoomTag $w 'Shelf card Two|Test') -or (Find-RoomTag $w 'Shelf card Two|Demo')){throw 'Favorites did not persist'}
    $w.Width=620;$w.Height=450;$w.UpdateLayout()
    Press-Room 'Room quiet'
    Press-Room 'Room Before play'
    Press-Room 'Check links'
    if($w.GetType().GetField('tick',$flags).GetValue($w).IsEnabled -or $requests -ne 1){throw 'Unexpected quiet work'}
    Write-Output 'PASS favorites round trip, picture restore and compact quiet controls'
} finally {$w.Close()}
