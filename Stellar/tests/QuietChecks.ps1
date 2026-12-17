# Local, synthetic WPF check. Run in a fresh Windows PowerShell 5.1 STA host.
param([switch] $Baseline,[string] $Runtime=(Split-Path $PSScriptRoot),[int] $Seconds=12)
$ErrorActionPreference='Stop'
if ($Seconds -lt 5 -or $Seconds -gt 30) { throw 'Choose a bounded 5 to 30 second sample.' }
$fixture=Split-Path $PSScriptRoot
foreach ($name in 'Desktop.layout.json','Desktop.local.json') {
    if (Test-Path -LiteralPath (Join-Path $fixture $name)) { throw 'Use a clean synthetic fixture.' }
}
. (Join-Path $Runtime 'Workspace.Types.ps1')
# One end-of-sample event. Count the existing application timers without polling.
Add-Type -ReferencedAssemblies 'System',([Windows.Point].Assembly.Location) -TypeDefinition @'
using System;
using System.Diagnostics;
using System.Runtime.InteropServices;
using System.Windows.Threading;
public static class StellarObservation {
    [DllImport("kernel32.dll")] static extern bool QueryProcessCycleTime(IntPtr process,out ulong cycles);
    public static string Measure(DispatcherTimer tick, DispatcherTimer hide, int ms){
        int count=0, notices=0;
        EventHandler main=(s,e)=>count++;
        EventHandler alerts=(s,e)=>notices++;
        var frame=new DispatcherFrame();
        var end=new DispatcherTimer {Interval=TimeSpan.FromMilliseconds(ms)};
        end.Tick+=(s,e)=>{end.Stop();frame.Continue=false;};
        tick.Tick+=main;hide.Tick+=alerts;
        try {
            using(var process=Process.GetCurrentProcess()){
                var startMemory=process.PrivateMemorySize64;
                var initial=process.TotalProcessorTime;
                ulong a,b;
                if(!QueryProcessCycleTime(process.Handle,out a))throw new InvalidOperationException();
                var watch=Stopwatch.StartNew();
                end.Start();Dispatcher.PushFrame(frame);watch.Stop();
                if(!QueryProcessCycleTime(process.Handle,out b))throw new InvalidOperationException();
                var used=(process.TotalProcessorTime-initial).TotalMilliseconds;
                process.Refresh();
                return String.Format(System.Globalization.CultureInfo.InvariantCulture,
                    "spanMs={0} ticks={1} notices={2} cpuMs={3:F3} millionCycles={4:F2} privateMiB={5:F1}->{6:F1}",
                    watch.ElapsedMilliseconds,count,notices,used,(b-a)/1e6,startMemory/1048576d,process.PrivateMemorySize64/1048576d);
            }
        } finally {end.Stop();tick.Tick-=main;hide.Tick-=alerts;}
    }
}
'@
$w=[Stellar.Workspace]::new($fixture)
$flags=[Reflection.BindingFlags]'Instance,NonPublic'
$wt=$w.GetType()
function Read-QuietField([string] $name,$obj=$w){return ,$obj.GetType().GetField($name,$flags).GetValue($obj)}
function Invoke-QuietMethod([string] $name,[object[]] $values=@()){$wt.GetMethod($name,$flags).Invoke($w,$values)}
function Update-QuietLayout {
    $w.Dispatcher.Invoke([Action]{},[Windows.Threading.DispatcherPriority]::ApplicationIdle)
    $w.UpdateLayout()
}
function Find-QuietButton($node,$tag) {
    if($node -is [Windows.Controls.Button] -and $node.Tag -ceq $tag -and $node.IsVisible){return $node}
    for($i=0;$i -lt [Windows.Media.VisualTreeHelper]::GetChildrenCount($node);$i++){
        $match=Find-QuietButton ([Windows.Media.VisualTreeHelper]::GetChild($node,$i)) $tag
        if($match){return $match}
    }
}
function Invoke-QuietButton([string]$tag){
    Update-QuietLayout
    $btn=Find-QuietButton $w $tag
    if(!$btn -or !$btn.IsEnabled){throw "Missing control $tag"}
    $btn.RaiseEvent([Windows.RoutedEventArgs]::new([Windows.Controls.Button]::ClickEvent))
    Update-QuietLayout
}
function Wait-QuietStatus {
    for($i=0;$i -lt 80;$i++){
        Update-QuietLayout
        if(!(Read-QuietField 'sampling')){return}
        Start-Sleep -Milliseconds 60
    }
    throw 'Read timed out.'
}
$timer=Read-QuietField 'tick'
$hide=Read-QuietField 'hide'
function Measure-QuietState([string]$name,[bool]$paused){
    if($w.IsActive){throw 'Test window should never be active.'}
    $before=Read-QuietField 'readings'
    $history=(Read-QuietField 'usage').Count
    $result=[StellarObservation]::Measure($timer,$hide,1000*$Seconds)
    Write-Output "$name $result"
    if($paused -and ($timer.IsEnabled -or $hide.IsEnabled -or $result -notmatch ' ticks=0 notices=0 ')){throw "Timer activity in $name"}
    if(!$paused -and $result -match ' ticks=0 '){throw "Expected a normal timer in $name"}
    if((Read-QuietField 'usage').Count -ne $history -or (Read-QuietField 'readings') -ne $before){throw "Unexpected background sampling in $name"}
}
$w.PreviewFrame($true)
$w.ShowActivated=$false
$w.ShowInTaskbar=$false
$w.WindowStartupLocation='Manual'
$w.Left=-30000;$w.Top=-30000;$w.Width=1024;$w.Height=720
try {
    $w.Show()
    Wait-QuietStatus
    if($w.IsActive -or $w.Left -gt -10000){throw 'Expected a nonactive offscreen window.'}
    Invoke-QuietButton 'Start Task Manager'
    Invoke-QuietButton 'System status'
    $null=[StellarObservation]::Measure($timer,$hide,5000)
    Measure-QuietState 'normal-inactive' $false
    $w.Hide()
    Update-QuietLayout
    $null=[StellarObservation]::Measure($timer,$hide,5000)
    Measure-QuietState 'hidden' (!$Baseline)
    if($Baseline){return}
    $w.Show()
    Wait-QuietStatus
    if(!$timer.IsEnabled){throw 'Visibility did not restore normal operation.'}
    $prefs=Read-QuietField 'prefs'
    $original=$prefs.ReduceMotion
    Invoke-QuietButton 'Quiet mode'
    if(!(Read-QuietField 'quiet') -or (Read-QuietField 'sample') -or (Read-QuietField 'petals').Children.Count -or
        $wt.GetProperty('CanAnimate',$flags).GetValue($w)){throw 'Quiet did not suspend work.'}
    Invoke-QuietButton 'Calendar'
    Invoke-QuietButton 'Next month'
    Invoke-QuietButton 'Today'
    Invoke-QuietButton 'Close Calendar'
    Invoke-QuietButton 'Minimize Task Manager'
    Invoke-QuietButton 'Task Manager'
    if(Read-QuietField 'sample'){throw 'Task sampling restarted in quiet mode.'}
    Invoke-QuietButton 'System status'
    $old=Read-QuietField 'readings'
    Invoke-QuietButton 'Read status'
    Wait-QuietStatus
    if((Read-QuietField 'readings') -eq $old){throw 'Manual refresh failed.'}
    $w.Hide();$w.Show();Update-QuietLayout
    # Keep the cost of restoring the visual tree separate from steady idle samples.
    Write-Output ("quiet-transition "+[StellarObservation]::Measure($timer,$hide,5000))
    Measure-QuietState 'quiet-visible' $true
    Measure-QuietState 'quiet-repeat' $true
    $used=Invoke-QuietMethod 'Shortcut' @([Windows.Input.Key]::Q,[Windows.Input.ModifierKeys]'Control+Shift')
    Wait-QuietStatus
    if(!$used -or !$timer.IsEnabled -or !(Read-QuietField 'sample') -or !$prefs.Night -or !$prefs.Flowers -or
        $prefs.ReduceMotion -ne $original){throw 'Resume did not preserve appearance or restore live work.'}
    Invoke-QuietButton 'Quiet settings'
    Invoke-QuietButton 'Quiet mode'
    Wait-QuietStatus
    if(!$timer.IsEnabled -or (Read-QuietField 'quiet')){throw 'Taskbar resume failed.'}
    $null=[StellarObservation]::Measure($timer,$hide,5000)
    Measure-QuietState 'normal-resumed' $false
    if(Test-Path -LiteralPath (Join-Path $fixture 'Desktop.layout.json')){throw 'Unexpected persisted settings.'}
    Write-Output 'PASS quiet, manual refresh, calendar, monitor suspension, resume, intact session preferences'
} finally { $w.Close() }
