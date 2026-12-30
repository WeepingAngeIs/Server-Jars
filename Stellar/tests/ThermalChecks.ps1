# Isolated UI and fixed packets. Never ask for elevation or invoke a real sensor.
$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot
$folder=Join-Path ([IO.Path]::GetTempPath()) ('Stellar-thermal-'+[Guid]::NewGuid().ToString('N'))
[void][IO.Directory]::CreateDirectory($folder)
$example=Join-Path $folder 'Desktop.example.json'
Copy-Item -LiteralPath (Join-Path $project 'Desktop.example.json') -Destination $example
. (Join-Path $project 'Workspace.Types.ps1')
Add-Type -TypeDefinition @'
using System.Collections.Generic;
public static class ExampleGraphics {
    public static int Count;
    public static void Read(Dictionary<string,double> v){
        Count++;
        v["GPU"]=67;
        v["GPU load"]=48;
        v["VRAM used"]=3.25;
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
function Wait-Sample {
    $panel=Read-Field 'temperatures'
    for($i=0;$i -lt 100;$i++){
        Update-Display
        if(!(Read-Field 'busy' $panel)){return}
        Start-Sleep -Milliseconds 30
    }
    throw "Panel timed out after $([ExampleGraphics]::Count) requests. Visible=$((Read-Field 'Page' $panel).IsVisible)."
}
function Invoke-HeatKey {
    $mods=[Windows.Input.ModifierKeys]::Control -bor [Windows.Input.ModifierKeys]::Shift
    $used=$w.GetType().GetMethod('Shortcut',$flags).Invoke($w,[object[]]@([Windows.Input.Key]::T,$mods))
    if(!$used){throw 'Temperature shortcut not handled.'}
    Update-Display
}
try{
    $field=$w.GetType().GetField('readGraphics',$flags)
    $field.SetValue($w,[Delegate]::CreateDelegate($field.FieldType,[ExampleGraphics].GetMethod('Read')))
    $type=$w.GetType().GetNestedType('AlienwareReader',[Reflection.BindingFlags]::NonPublic)
    $reader=[Activator]::CreateInstance($type,$true)
    $synthetic=[Collections.Generic.Dictionary[string,double]]::new()
    try{
        # Exercise the same protocol with a child with no elevation and only
        # synthetic input. Refuse to start if a real provider reference remains.
        $request=$type.GetMethod('Request',$flags).Invoke($reader,$null)
        $script=$request.Arguments
        if($request.Verb -ne 'runas' -or $script -notmatch 'Thermal_Information' -or
            $script -match 'Thermal_Control|Set-CimInstance|Invoke-Expression|Start-Process'){throw 'Review sensor commands.'}
        $script=$script -replace '(?m)^ \$d=Get-CimInstance[^\r\n]*',' $$d=1'
        $script=$script -replace '(?m)^  \$r=Invoke-CimMethod[^\r\n]*','  $$r=@{argr=$(switch($$op){2{514} 3{(50,51,257,262)[$$index]} 4{if($$index -eq 1){80}else{70}} 5{3000+$$index}})}'
        if($script -match 'CimInstance|CimMethod|root\\wmi|Thermal_Information|AWCC'){throw 'Incomplete simulation.'}
        $childInfo=[Diagnostics.ProcessStartInfo]::new($request.FileName,$script)
        $childInfo.CreateNoWindow=$true
        $childInfo.UseShellExecute=$false
        $childInfo.WorkingDirectory=[Environment]::SystemDirectory
        $childInfo.RedirectStandardError=$true
        $pipe=Read-Field 'pipe' $reader
        $pending=$pipe.BeginWaitForConnection($null,$null)
        $child=[Diagnostics.Process]::Start($childInfo)
        if(!$pending.AsyncWaitHandle.WaitOne(8000)){throw 'Simulated reader did not connect.'}
        $pipe.EndWaitForConnection($pending)
        foreach($i in 1,2){
            $synthetic.Clear()
            $type.GetMethod('Read',$flags).Invoke($reader,[object[]]@($synthetic))
            if($synthetic['CPU'] -ne 80 -or $synthetic['GPU'] -ne 70 -or $synthetic['Fan 1'] -ne 3050 -or
                $synthetic['Fan 2'] -ne 3051 -or $synthetic.Count -ne 4){throw 'Invalid channel decoding.'}
        }
    }finally{$reader.Dispose()}
    if(!$child.WaitForExit(5500) -or $child.ExitCode -ne 0){throw 'Simulated child did not exit cleanly.'}
    $child.Dispose()
    $unknown=[Collections.Generic.Dictionary[string,double]]::new()
    $packet=[byte[]](@(255)*20)
    $type.GetMethod('Decode',$static).Invoke($null,[object[]]@($packet,$unknown))
    if($unknown.Count){throw 'Sentinel displayed as valid.'}
    Write-Output 'PASS two synthetic CPU, GPU and fan packets, missing sensors and exit on disconnect without elevation'
    $w.ShowInTaskbar=$false;$w.ShowActivated=$false
    $w.WindowStartupLocation='Manual';$w.Left=-30000;$w.Top=-30000
    $w.Show();Update-Display
    Invoke-PanelButton 'Task Manager'
    if([ExampleGraphics]::Count -or (Read-Field 'temperatures')){throw 'Automatic sensor read.'}
    Invoke-PanelButton 'Show temperatures'
    Wait-Sample
    $panel=Read-Field 'temperatures'
    if((Read-Field 'reader' $panel) -or (Read-Field 'sample') -or [ExampleGraphics]::Count -ne 1){throw 'Unexpected connection or polling.'}
    if((Get-ItemByTag 'Thermal CPU 1').Text -ne 'Unavailable'){throw 'Missing CPU misidentified.'}
    $present=$panel.GetType().GetMethod('Present',$flags)
    $synthetic['GPU load']=61
    $present.Invoke($panel,[object[]]@($synthetic));Update-Display
    Invoke-PanelButton 'Pin temperatures'
    Invoke-PanelButton 'Game Room'
    Invoke-PanelButton 'Close Game Room'
    Invoke-PanelButton 'Task Manager'
    if((Read-Field 'temperatures') -ne $panel -or (Read-Field 'baseline' $panel).Count -ne 5){throw 'Switching tools lost thermal session.'}
    Invoke-PanelButton 'Temperature units'
    if((Get-ItemByTag 'Thermal CPU 1').Text -ne ('176 '+[char]176+'F') -or
       (Get-ItemByTag 'Thermal Fan 1 1').Text -ne '3050 RPM'){throw 'Units or fan conversion.'}
    $synthetic['CPU']=70
    $synthetic['Fan 1']=3250
    $synthetic['GPU load']=54
    $present.Invoke($panel,[object[]]@($synthetic));Update-Display
    if((Get-ItemByTag 'Thermal CPU 3').Text -ne ('-18 '+[char]176+'F') -or
       (Get-ItemByTag 'Thermal Fan 1 3').Text -ne '+200 RPM' -or
       (Get-ItemByTag 'Thermal GPU load 3').Text -ne '-7 pp'){throw 'Signed changes or temperature conversion failed.'}
    if((Get-ItemByTag 'Thermal CPU 2').Text -notlike '176 *'){throw 'Peak discarded.'}
    Invoke-PanelButton 'Reset temperature peaks'
    if((Get-ItemByTag 'Thermal CPU 2').Text -notlike '158 *' -or [ExampleGraphics]::Count -ne 1){throw 'Reset changed sampling.'}
    if((Get-ItemByTag 'Thermal CPU 3').Text -notlike '-18 *'){throw 'Reset cleared the pin.'}
    # Exercise real process exit notification with a disposable, unprivileged
    # local child. It has no arguments from the desktop or access to sensors.
    $session=[Activator]::CreateInstance($type,$true)
    $panel.GetType().GetField('reader',$flags).SetValue($panel,$session)
    $panel.GetType().GetMethod('WatchReader',$flags).Invoke($panel,[object[]]@($session))
    $info=[Diagnostics.ProcessStartInfo]::new([IO.Path]::Combine([Environment]::SystemDirectory,'cmd.exe'),'/d /c exit 0')
    $info.UseShellExecute=$false;$info.CreateNoWindow=$true
    $type.GetMethod('Watch',$flags).Invoke($session,[object[]]@([Diagnostics.Process]::Start($info)))
    for($i=0;$i -lt 100 -and (Read-Field 'reader' $panel);$i++){Start-Sleep -Milliseconds 30;Update-Display}
    if((Read-Field 'reader' $panel) -or (Get-ItemByTag 'Thermal CPU 1').Text -ne 'Unavailable' -or
        (Read-Field 'baseline' $panel)['CPU'] -ne 80 -or (Read-Field 'peak' $panel).ContainsKey('CPU') -or
        (Read-Field 'baseline' $panel).ContainsKey('Fan 1') -or (Read-Field 'peak' $panel).ContainsKey('Fan 1') -or
        !(Read-Field 'baseline' $panel).ContainsKey('GPU') -or [ExampleGraphics]::Count -ne 1){throw 'Expired readings, extra sampling or GPU pin loss.'}
    Write-Output 'PASS expiration drops CPU and fan readings without polling, preserving only the CPU pin and driver readings'
    Invoke-HeatKey;Wait-Sample
    if((Read-Field 'temperatures') -ne $panel -or (Get-ItemByTag 'Thermal GPU load 3').Text -ne '-13 pp'){throw 'Keyboard refresh lost comparison.'}
    $checks=0
    foreach($size in @(@(620,450),@(1024,720),@(1500,880))){
        $w.Width=$size[0];$w.Height=$size[1]
        foreach($zoom in 90,100,125,150){
            $w.GetType().GetMethod('ChangeScale',$flags).Invoke($w,[object[]]@($zoom))
            Update-Display
            foreach($tag in 'Pin temperatures','Temperature units','Read temperatures','Live temperatures','Reset temperature peaks','Thermal GPU 3'){
                $item=Get-ItemByTag $tag
                $item.BringIntoView()
                Update-Display
                $center=$item.TranslatePoint([Windows.Point]::new($item.ActualWidth/2,$item.ActualHeight/2),$w)
                $hit=$w.InputHitTest($center)
                if(!$hit -or ($hit -ne $item -and !$item.IsAncestorOf($hit))){throw "Unreachable $tag at $zoom percent"}
                $checks++
            }
        }
    }
    if([ExampleGraphics]::Count -ne 2 -or (Read-Field 'temperatures') -ne $panel){throw 'Scaling changed session or polled.'}
    Write-Output "PASS $checks pinned panel hit tests, three window sizes and four scales without rereading sensors"
    if((Get-ItemByTag 'Thermal CPU 1').Text -ne 'Unavailable' -or (Read-Field 'peak' $panel).ContainsKey('CPU')){throw 'Stale CPU retained.'}
    $present.Invoke($panel,[object[]]@($synthetic));Update-Display
    if((Get-ItemByTag 'Thermal CPU 3').Text -notlike '-18 *' -or (Get-ItemByTag 'Thermal CPU 2').Text -notlike '158 *'){throw 'CPU pin or peak incorrect after reconnect.'}
    Invoke-PanelButton 'Pin temperatures'
    if((Read-Field 'baseline' $panel).Count -or (Find-Element $w 'Thermal GPU 3')){throw 'Unpin retained comparison.'}
    Write-Output 'PASS signed changes, peak reset, tool switching, keyboard refresh and unpin'
    Invoke-PanelButton 'Live temperatures'
    if(!$w.IsActive -and (Get-ItemByTag 'Thermal status').Text -notmatch 'Live paused'){throw 'Inactive panel claimed live updates.'}
    $tick=Read-Field 'sample'
    $tick.Invoke();$tick.Invoke()
    if([ExampleGraphics]::Count -ne 2){throw 'Oversampling.'}
    $tick.Invoke();Wait-Sample
    if([ExampleGraphics]::Count -ne 3){throw 'Live sample missing.'}
    Invoke-PanelButton 'Task overview'
    if((Read-Field 'temperatures') -or !(Read-Field 'stopped' $panel)){throw 'Leaked reader after tab change.'}
    Invoke-HeatKey;Wait-Sample
    if([ExampleGraphics]::Count -ne 4){throw 'Direct keyboard access failed.'}
    Invoke-PanelButton 'Live temperatures'
    Invoke-PanelButton 'Quiet mode'
    Invoke-HeatKey
    if([ExampleGraphics]::Count -ne 4){throw 'Shortcut bypassed quiet suspension.'}
    if((Read-Field 'sample') -or (Read-Field 'temperatures') -or (Get-ItemByTag 'Show temperatures').IsEnabled){throw 'Quiet retained sensors.'}
    if([IO.Directory]::GetFiles($folder).Length -ne 1){throw 'Unexpected sensor data on disk.'}
    Write-Output 'PASS on-demand panel, unit switch, peak and reset, unplug, six-second tick, tab cleanup, quiet and no saved samples'
} finally {
    $w.Close()
    [IO.File]::Delete($example)
    [IO.Directory]::Delete($folder)
}
