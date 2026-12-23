# Windows runner only. Every handoff is captured. No installed game or process inventory.
$ErrorActionPreference='Stop'
if ($env:GITHUB_ACTIONS -cne 'true' -or !$env:RUNNER_TEMP) {throw 'Use a hosted Windows fixture.'}
$source=Split-Path $PSScriptRoot
. (Join-Path $source 'Workspace.Types.ps1')
$folder=Join-Path $env:RUNNER_TEMP ('Stellar gaming '+[guid]::NewGuid().ToString('N'))
[void][IO.Directory]::CreateDirectory($folder)
$catalog=Join-Path $folder 'Desktop.local.json'
$launch=Join-Path $folder 'Local.json'
$dummy=Join-Path $folder 'Synthetic.lnk'
[IO.File]::WriteAllText($dummy,'Not a real shortcut')
$hash=(Get-FileHash -LiteralPath $dummy).Hash
$labels=@('A really long name for this test','Notes','Music','Library','Pictures','Sketch')
$tiles=@($labels|ForEach-Object {@{Label=$_}})
@{Profiles=@(@{Name='Everyday';Apps=$tiles},@{Name='Play';Apps=@(@{Label='Fixture Game'},@{Label='No route'})})} |
    ConvertTo-Json -Depth 7 | Set-Content -LiteralPath $catalog -Encoding UTF8
function Set-StellarRoute([string]$value) {
    @{Profiles=@(@{Name='Play';Color='#FF9ED4';Apps=@(@{Label='Fixture Game';Target=$value})});Compress=@()} |
        ConvertTo-Json -Depth 7 | Set-Content -LiteralPath $launch -Encoding UTF8
}
Set-StellarRoute $dummy
$w=[Stellar.Workspace]::new($folder)
$flags=[Reflection.BindingFlags]'Instance,NonPublic'
$type=$w.GetType()
function Get-StellarField([string]$name){return ,$type.GetField($name,$flags).GetValue($w)}
function Invoke-StellarMethod([string]$name,[object[]]$paramsList=@()){$type.GetMethod($name,$flags).Invoke($w,$paramsList)}
function Update-StellarView{
    $w.Dispatcher.Invoke([Action]{},[Windows.Threading.DispatcherPriority]::ApplicationIdle)
    $w.UpdateLayout()
}
function Find-StellarTag($element,$tag){
    if($element -is [Windows.FrameworkElement] -and $element.Tag -ceq $tag -and $element.IsVisible){return $element}
    for($i=0;$i -lt [Windows.Media.VisualTreeHelper]::GetChildrenCount($element);$i++){
        $found=Find-StellarTag ([Windows.Media.VisualTreeHelper]::GetChild($element,$i)) $tag
        if($found){return $found}
    }
}
function Get-StellarTag([string]$tag){
    $ctrl=Find-StellarTag $w $tag
    if(!$ctrl){throw "Missing $tag"}
    return $ctrl
}
function Invoke-StellarClick([string]$tag){
    $b=Get-StellarTag $tag
    if(!$b.IsEnabled){throw "Disabled $tag"}
    $b.RaiseEvent([Windows.RoutedEventArgs]::new([Windows.Controls.Button]::ClickEvent))
    Update-StellarView
}
function Assert-StellarReachable([string]$tag){
    $b=Get-StellarTag $tag
    $mid=$b.TranslatePoint([Windows.Point]::new($b.ActualWidth/2,$b.ActualHeight/2),$w)
    $hit=$w.InputHitTest($mid)
    if($b.ActualWidth -lt 10 -or $b.ActualHeight -lt 10 -or !$hit -or ($hit -ne $b -and !$b.IsAncestorOf($hit))){
        throw "Obstructed $tag at $($w.Width)x$($w.Height) and $((Get-StellarField 'prefs').ScalePercent)%"
    }
}
$script:requests=0
$script:rejected=$false
$script:last=$null
$type.GetField('playRequest',$flags).SetValue($w,[Action[Diagnostics.ProcessStartInfo]]{
    param($request)
    $script:requests++
    $script:last=$request
    if($script:rejected){throw 'Simulated failure'}
})
try{
    $w.Width=1140;$w.Height=765
    $w.PreviewFrame($true)
    $w.Show()
    Update-StellarView
    $search=Get-StellarTag 'Find apps'
    $search.Text='fixTure';Update-StellarView
    if(Find-StellarTag $w 'Menu Notes'){throw 'Unrelated match'}
    Invoke-StellarClick 'Menu Fixture Game'
    if($requests -or (Get-StellarField 'active').Name -ne 'Play'){throw 'Search must open a card only'}
    Set-StellarRoute 'steam://rungameid/1'
    Invoke-StellarClick 'Launch'
    if($requests){throw 'A changed mapping was accepted'}
    Set-StellarRoute $dummy
    Invoke-StellarClick 'Launch'
    if($requests -ne 1 -or $last.FileName -cne $dummy -or $last.Arguments -or !$last.UseShellExecute -or (Get-StellarField 'quiet')){throw 'Invalid normal handoff'}
    $script:rejected=$true
    Invoke-StellarClick 'Launch quietly'
    if($requests -ne 2 -or (Get-StellarField 'quiet') -or $w.WindowState -eq 'Minimized'){throw 'Failure changed desktop state'}
    $script:rejected=$false
    Invoke-StellarClick 'Launch quietly'
    if($requests -ne 3 -or !(Get-StellarField 'quiet') -or $w.WindowState -ne 'Minimized' -or (Get-StellarField 'tick').IsEnabled){throw 'Quiet handoff did not suspend'}
    $w.WindowState='Normal';Update-StellarView
    Invoke-StellarClick 'Quiet mode'
    Invoke-StellarClick 'Open No route'
    if(Find-StellarTag $w 'Launch'){throw 'An unmatched label offered a launch'}
    Invoke-StellarClick 'Close App'
    if((Get-FileHash -LiteralPath $dummy).Hash -ne $hash){throw 'Shortcut modified'}
    Write-Output 'PASS cross-space search, preview, changed route refusal, captured shortcut, failure, quiet minimize, resume and no route'
    Invoke-StellarClick 'Start'
    Invoke-StellarClick 'Space Everyday'
    Invoke-StellarClick 'Start'
    foreach($label in $labels[3..5]){Invoke-StellarClick "Pin $label"}
    Invoke-StellarClick 'Minimize Start'
    if((Get-StellarField 'prefs').Pins['Everyday'].Count -ne 6){throw 'Six-pin fixture not ready'}
    Invoke-StellarClick 'Task Manager'
    Invoke-StellarClick 'Top processes'
    $names=[string[]]@('Studio','Demo game','Companion','Unknown')
    $cpu=[double[]]@(1.0,14.2,2.8,-1.0)
    $mem=[long[]]@(3GB,1GB,512MB,40MB)
    Invoke-StellarMethod 'ShowProcessRows' @($names,$cpu,$mem)
    Update-StellarView
    if((Get-StellarTag 'Process row 0').Text -ne 'Demo game'){throw 'CPU sort'}
    Invoke-StellarClick 'Sort memory'
    if((Get-StellarTag 'Process row 0').Text -ne 'Studio'){throw 'Memory sort'}
    Invoke-StellarClick 'Sort name'
    if((Get-StellarTag 'Process row 0').Text -ne 'Companion'){throw 'Name sort'}
    (Get-StellarTag 'Process filter').Text='GAME'
    Update-StellarView
    if((Get-StellarTag 'Process row 0').Text -ne 'Demo game' -or (Find-StellarTag $w 'Process row 1')){throw 'Filter'}
    Invoke-StellarClick 'Clear processes'
    if(Find-StellarTag $w 'Process row 0'){throw 'Clear'}
    Invoke-StellarMethod 'ShowProcessRows' @($names,$cpu,$mem)
    Invoke-StellarClick 'Quiet mode'
    if((Get-StellarField 'processView') -or (Get-StellarField 'sample') -or (Get-StellarTag 'Top processes').IsEnabled){throw 'Quiet retained readings'}
    Invoke-StellarClick 'Quiet mode'
    if(!(Get-StellarField 'sample')){throw 'Resume failed'}
    Write-Output 'PASS process ranking, unknown value, filter, clear, quiet suspension and resume with synthetic rows'
    $checks=0
    foreach($size in @(@(620,450),@(780,555),@(1120,740),@(1600,950))){
        $w.Width=$size[0];$w.Height=$size[1]
        foreach($zoom in 90,100,110,125,150){
            Invoke-StellarMethod 'ChangeScale' @($zoom)
            Update-StellarView
            foreach($tag in 'Start','System status','Calendar','Quiet mode','Pinned Sketch','Close Task Manager','Picture Task Manager','Move Task Manager','Top processes','Show temperatures','PC CPU','PC Memory'){
                Assert-StellarReachable $tag
                $checks++
            }
        }
    }
    Write-Output "PASS $checks actual WPF hit tests for four window sizes and five interface scales with six pins"
    Invoke-StellarClick 'Close Task Manager'
    Invoke-StellarClick 'System status'
    Invoke-StellarClick 'Scale 125'
    Invoke-StellarClick 'Save desktop'
    if((Get-Content -Raw -LiteralPath (Join-Path $folder 'Desktop.layout.json')|ConvertFrom-Json).ScalePercent -ne 125){throw 'Size did not persist'}
    Write-Output 'PASS persisted interface scale'
} finally { $w.Close() }
