# Isolated WPF interaction using synthetic defaults. No real sound or display query.
$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot
$folder=Join-Path ([IO.Path]::GetTempPath()) ('Stellar-gear-'+[Guid]::NewGuid().ToString('N'))
[void][IO.Directory]::CreateDirectory($folder)
$example=Join-Path $folder 'Desktop.example.json'
Copy-Item -LiteralPath (Join-Path $project 'Desktop.example.json') -Destination $example
. (Join-Path $project 'Workspace.Types.ps1')
Add-Type -TypeDefinition @'
using System;
using System.Threading;
public static class ExampleGear {
    public static int Calls, Reveal;
    public static object Fixture;
    public static bool Fail;
    public static void Graphics(System.Collections.Generic.Dictionary<string,double> values){
        values["GPU"]=60;
    }
    public static ManualResetEvent Gate=new ManualResetEvent(true);
    public static T Read<T>(bool reveal){
        Interlocked.Increment(ref Calls);
        if(reveal)Interlocked.Increment(ref Reveal);
        if(!Gate.WaitOne(12000) || Fail)throw new InvalidOperationException();
        return (T)Fixture;
    }
}
'@
$flags=[Reflection.BindingFlags]'NonPublic,Instance'
$static=[Reflection.BindingFlags]'NonPublic,Static'
$w=[Stellar.Workspace]::new($folder)
function Read-Field($name,$node=$w){return ,$node.GetType().GetField($name,$flags).GetValue($node)}
function Update-Display {
    $w.Dispatcher.Invoke([Action]{},[Windows.Threading.DispatcherPriority]::ApplicationIdle)
    $w.UpdateLayout()
}
function Find-Element($node,$name){
    if($node -is [Windows.FrameworkElement] -and $node.Tag -ceq $name -and $node.IsVisible){return $node}
    for($i=0;$i -lt [Windows.Media.VisualTreeHelper]::GetChildrenCount($node);$i++){
        $value=Find-Element ([Windows.Media.VisualTreeHelper]::GetChild($node,$i)) $name
        if($value){return $value}
    }
}
function Get-ItemByTag($name){
    $item=Find-Element $w $name
    if(!$item){throw "Missing $name"}
    return $item
}
function Invoke-PanelButton($name){
    $item=Get-ItemByTag $name
    if(!$item.IsEnabled){throw "Disabled $name"}
    $item.RaiseEvent([Windows.RoutedEventArgs]::new([Windows.Controls.Button]::ClickEvent))
    Update-Display
}
function Wait-Gear {
    $panel=Read-Field 'gear'
    for($n=0;$n -lt 300;$n++){
        Update-Display
        if($panel -and !(Read-Field 'busy' $panel)){return}
        Start-Sleep -Milliseconds 30
    }
    throw 'Gear check never finished.'
}
function Invoke-GearKey {
    $mods=[Windows.Input.ModifierKeys]::Control -bor [Windows.Input.ModifierKeys]::Shift
    $used=$w.GetType().GetMethod('Shortcut',$flags).Invoke($w,[object[]]@([Windows.Input.Key]::G,$mods))
    if(!$used){throw 'Gear shortcut not handled.'}
    Update-Display
}
try{
    $type=$w.GetType().GetNestedType('GearValues',[Reflection.BindingFlags]::NonPublic)
    $fixture=[Activator]::CreateInstance($type,$true)
    $values=Read-Field 'Values' $fixture
    $names=Read-Field 'Names' $fixture
    $source=$w.GetType().GetField('readGear',$flags)
    $method=[ExampleGear].GetMethod('Read').MakeGenericMethod([Type[]]@($type))
    $source.SetValue($w,[Delegate]::CreateDelegate($source.FieldType,$method))
    [ExampleGear]::Fixture=$fixture
    $graphics=$w.GetType().GetField('readGraphics',$flags)
    $graphics.SetValue($w,[Delegate]::CreateDelegate($graphics.FieldType,[ExampleGear].GetMethod('Graphics')))
    $level=$type.GetMethod('Level',$static)
    $display=$type.GetMethod('Display',$static)
    $capacity=$type.GetMethod('Capacity',$static)
    $values[0]=$level.Invoke($null,@([single]0.25,$true))
    $values[1]='No default'
    $values[2]=$level.Invoke($null,@([single]0.75,$null))
    $values[3]=$level.Invoke($null,@([single]::NaN,$false))
    $values[4]=$capacity.Invoke($null,@([uint64]1GB,[uint64]4GB))
    $values[5]=$capacity.Invoke($null,@([uint64]5GB,[uint64]4GB))
    $values[6]=$display.Invoke($null,@([uint32]2560,[uint32]1440,[uint32]165))
    $names[0]='Example speakers '+('WideDeviceName'*5)
    $names[2]='Example headset'
    if($values[0] -notlike 'Muted*25%' -or $values[2] -notlike '75%*Mute unknown' -or
       $values[3] -ne 'Unavailable' -or $values[4] -notlike '1* of 4* GiB' -or $values[5] -ne 'Unavailable' -or
       $values[6] -notlike '2560*1440*165 Hz'){throw 'Wrong reading or unit.'}
    if($display.Invoke($null,@([uint32]1920,[uint32]1080,[uint32]1)) -notlike '*Rate unknown' -or
       $level.Invoke($null,@([single]0.001,$false)) -ne '<1%' -or
       $level.Invoke($null,@([single]::NaN,$true)) -ne 'Muted'){throw 'Misleading defaults.'}
    Write-Output 'PASS audio levels, mute, display, capacity and unknown values'
    $w.ShowInTaskbar=$false;$w.ShowActivated=$false
    $w.WindowStartupLocation='Manual';$w.Left=-30000;$w.Top=-30000
    $w.Show();Update-Display
    Invoke-PanelButton 'Game Room'
    if([ExampleGear]::Calls){throw 'Automatic gear read.'}
    Invoke-PanelButton 'Room Gear check';Wait-Gear
    if([ExampleGear]::Calls -ne 1 -or [ExampleGear]::Reveal -or (Find-Element $w 'Gear name 0')){throw 'Unexpected read or name disclosure.'}
    for($i=0;$i -lt 7;$i++){
        if((Get-ItemByTag "Gear value $i").Text -cne $values[$i]){throw "Wrong card $i"}
    }
    Invoke-PanelButton 'Gear names';Wait-Gear
    if([ExampleGear]::Reveal -ne 1 -or (Get-ItemByTag 'Gear name 0').Text -cne $names[0] -or
       (Get-ItemByTag 'Gear name 2').Text -cne $names[2]){throw 'Names missing.'}
    $checks=0
    foreach($size in @(@(620,450),@(1024,720),@(1500,880))){
        $w.Width=$size[0];$w.Height=$size[1]
        foreach($zoom in 90,100,125,150){
            $w.GetType().GetMethod('ChangeScale',$flags).Invoke($w,[object[]]@($zoom))
            Update-Display
            foreach($tag in 'Room Gear check','Gear refresh','Gear names','Windows Sound','Windows Display','Gear temperatures','Gear value 6'){
                $item=Get-ItemByTag $tag
                $item.BringIntoView();Update-Display
                $center=$item.TranslatePoint([Windows.Point]::new($item.ActualWidth/2,$item.ActualHeight/2),$w)
                $hit=$w.InputHitTest($center)
                if(!$hit -or ($hit -ne $item -and !$item.IsAncestorOf($hit))){throw "Unreachable $tag at $zoom percent"}
                $checks++
            }
        }
    }
    Invoke-PanelButton 'Gear names'
    if([ExampleGear]::Calls -ne 2 -or (Find-Element $w 'Gear name 0')){throw 'Polling or stale names.'}
    Write-Output "PASS $checks Gear hit tests at three sizes and four scales, no extra reads"
    [ExampleGear]::Fail=$true
    Invoke-GearKey;Wait-Gear
    if((Get-ItemByTag 'Gear status').Text -notlike 'Check unavailable*' -or
       (Get-ItemByTag 'Gear value 0').Text -eq $values[0]){throw 'Stale data on failure.'}
    [ExampleGear]::Fail=$false
    [void][ExampleGear]::Gate.Reset()
    Invoke-PanelButton 'Gear refresh'
    Invoke-GearKey
    if((Get-ItemByTag 'Gear names').IsEnabled){throw 'Controls enabled during read.'}
    Wait-Gear
    if([ExampleGear]::Calls -ne 4 -or (Get-ItemByTag 'Gear status').Text -notlike 'Check unavailable*'){throw 'Missing timeout.'}
    Invoke-GearKey
    if((Get-ItemByTag 'Gear status').Text -notlike '*still finishing*'){throw 'Overlapping checks.'}
    Invoke-PanelButton 'Room Library'
    [void][ExampleGear]::Gate.Set()
    for($n=0;$n -lt 100 -and (Read-Field 'gearInFlight');$n++){Start-Sleep -Milliseconds 20}
    Update-Display
    if((Read-Field 'gear') -or [ExampleGear]::Calls -ne 4){throw 'Late result revived old view.'}
    Invoke-GearKey;Wait-Gear
    if([ExampleGear]::Calls -ne 5 -or (Get-ItemByTag 'Gear status').Text -notlike 'Checked *'){throw 'Retry failed.'}
    Write-Output 'PASS keyboard, failure, timeout, no parallel requests, tab cleanup and recovery'
    Invoke-PanelButton 'Gear names';Wait-Gear
    $label=Get-ItemByTag 'Gear name 0'
    Invoke-PanelButton 'Minimize Game Room'
    if((Read-Field 'gear') -or $label.Text){throw 'Minimize retained names.'}
    Invoke-GearKey;Wait-Gear
    Invoke-PanelButton 'Quiet mode';Invoke-GearKey
    if((Get-ItemByTag 'Gear refresh').IsEnabled -or (Get-ItemByTag 'Room Gear check').IsEnabled -or
       (Get-ItemByTag 'Gear temperatures').IsEnabled){throw 'Quiet left readings enabled.'}
    Invoke-PanelButton 'Quiet mode'
    if([ExampleGear]::Calls -ne 7 -or [ExampleGear]::Reveal -ne 2 -or !(Get-ItemByTag 'Gear refresh').IsEnabled){throw 'Unexpected reads during restore or quiet.'}
    Invoke-PanelButton 'Gear temperatures'
    $heat=Read-Field 'temperatures'
    for($n=0;$n -lt 100 -and (Read-Field 'busy' $heat);$n++){Start-Sleep -Milliseconds 20;Update-Display}
    Invoke-PanelButton 'Pin temperatures'
    Invoke-PanelButton 'Task gear';Wait-Gear
    if([ExampleGear]::Calls -ne 8 -or (Read-Field 'temperatures') -ne $heat -or
       (Read-Field 'baseline' $heat)['GPU'] -ne 60){throw 'Lost temperature pin on return to Gear check.'}
    Write-Output 'PASS Task Manager links preserve the pinned temperature sample'
    if([IO.Directory]::GetFiles($folder).Length -ne 1){throw 'Unexpected data written.'}
    Write-Output 'PASS opt-in names, minimize, quiet, resume and no saved samples'
} finally {
    [void][ExampleGear]::Gate.Set()
    $w.Close()
    [IO.File]::Delete($example)
    [IO.Directory]::Delete($folder)
}
