# Only the synthetic desktop and injected aggregate series are exercised.
$ErrorActionPreference='Stop'
if ($env:GITHUB_ACTIONS -cne 'true' -or !$env:RUNNER_TEMP){throw 'Use the hosted Windows runner.'}
$project=Split-Path $PSScriptRoot
$folder=Join-Path $env:RUNNER_TEMP ('Stellar metrics '+[guid]::NewGuid().ToString('N'))
[void][IO.Directory]::CreateDirectory($folder)
Copy-Item -LiteralPath (Join-Path $project 'Desktop.example.json') -Destination $folder
. (Join-Path $project 'Workspace.Types.ps1')
$w=[Stellar.Workspace]::new($folder)
$flags=[Reflection.BindingFlags]'NonPublic,Instance'
$series=$w.GetType().GetField('taskSeries',$flags).GetValue($w)
$t=$series.GetType()
function Get-SeriesField([string]$name,$item=$series){return ,$item.GetType().GetField($name,$flags).GetValue($item)}
function Add-Sample([datetime]$at,[double]$cpu,[double]$ram,[double]$hostCpu,[double]$mib){
    $t.GetMethod('Add',$flags).Invoke($series,[object[]]@($at,$cpu,($ram*100/16),$hostCpu,$mib,$ram,16.0))
}
function Get-Recent{$t.GetMethod('Recent',$flags).Invoke($series,$null)}
function Find-Metric($node,[string]$tag){
    if($node -is [Windows.FrameworkElement] -and $node.Tag -ceq $tag -and $node.IsVisible){return $node}
    for($i=0;$i -lt [Windows.Media.VisualTreeHelper]::GetChildrenCount($node);$i++){
        $child=Find-Metric ([Windows.Media.VisualTreeHelper]::GetChild($node,$i)) $tag
        if($child){return $child}
    }
}
function Get-Metric([string]$tag){
    $found=Find-Metric $w $tag
    if(!$found){throw "Missing $tag"}
    return $found
}
function Click-Metric([string]$tag){
    $b=Get-Metric $tag
    if(!$b.IsEnabled){throw "Disabled $tag"}
    $b.RaiseEvent([Windows.RoutedEventArgs]::new([Windows.Controls.Button]::ClickEvent))
    $w.UpdateLayout()
}
function Assert-Change([int]$row,[double]$value,[string]$unit){
    $text=(Get-Metric "Compare $row 3").Text
    $expected=$(if($value -gt 0){'+'}else{''})+$value.ToString('0.0',[Globalization.CultureInfo]::CurrentCulture)+$unit
    if($text -cne $expected){throw "Wrong comparison in row $row"}
}
try{
    $w.ShowActivated=$false;$w.ShowInTaskbar=$false
    $w.WindowStartupLocation='Manual';$w.Left=-30000;$w.Top=-30000
    $w.Show()
    $w.Dispatcher.Invoke([Action]{},[Windows.Threading.DispatcherPriority]::ApplicationIdle)
    $w.UpdateLayout()
    Click-Metric 'Task Manager'
    foreach($n in 10,40,20){
        Click-Metric "History $n"
        if((Get-SeriesField 'Range') -ne $n){throw 'Trend range did not change.'}
    }
    Click-Metric 'Compare readings'
    if((Get-Metric 'Pin baseline').IsEnabled -or (Get-Recent)){throw 'Empty series produced a baseline.'}
    $at=[datetime]::UtcNow
    foreach($v in 10,100,20,40){
        Add-Sample $at $v 6 2 110
        $at=$at.AddSeconds(2)
    }
    if((Get-Recent) -or $t.GetMethod('Pin',$flags).Invoke($series,$null)){throw 'Incomplete baseline accepted.'}
    Add-Sample $at 30 6 2 110
    Click-Metric 'Compare readings'
    Click-Metric 'Pin baseline'
    $base=Get-SeriesField 'Baseline'
    if((Get-SeriesField 'Cpu' $base) -ne 30 -or (Get-Recent)){throw 'Median or disjoint window failed.'}
    foreach($v in 35,24,32,39){
        $at=$at.AddSeconds(2)
        Add-Sample $at $v 5 1 115
    }
    if(Get-Recent){throw 'Overlapping readings accepted.'}
    $at=$at.AddSeconds(2)
    Add-Sample $at 100 5 1 115
    Click-Metric 'Compare readings'
    Assert-Change 1 5 ' pp'
    Assert-Change 2 -1 ' GiB'
    Assert-Change 3 -1 ' pp'
    Assert-Change 4 5 ' MiB'
    Write-Output 'PASS task ranges, empty and partial states, distinct five-reading medians and signed CPU and memory units'
    $at=$at.AddSeconds(2)
    Add-Sample $at ([double]::NaN) 5 1 115
    Click-Metric 'Compare readings'
    if((Get-Metric 'Compare 1 3').Text -cne [string][char]0x2014){throw 'Unknown CPU was turned into a number.'}
    Assert-Change 2 -1 ' GiB'
    $at=$at.AddSeconds(12)
    Add-Sample $at 55 6 2 130
    if((Get-Recent) -or (Get-SeriesField 'Samples').Count -ne 1 -or (Get-SeriesField 'Baseline') -ne $base){throw 'Trend crossed a pause or lost the baseline.'}
    for($i=0;$i -lt 52;$i++){
        $at=$at.AddSeconds(2)
        Add-Sample $at 40 7 1 80
    }
    if((Get-SeriesField 'Samples').Count -ne 40){throw 'Unbounded history.'}
    Click-Metric 'Compare readings'
    Assert-Change 1 10 ' pp'
    Click-Metric 'Clear baseline'
    if((Get-SeriesField 'Baseline') -or (Get-Metric 'Clear baseline').IsEnabled){throw 'Baseline was not cleared.'}
    Click-Metric 'Quiet mode'
    if((Get-Metric 'Compare readings').IsEnabled -or $w.GetType().GetField('sample',$flags).GetValue($w)){throw 'Quiet mode did not stop monitoring.'}
    if([IO.Directory]::GetFiles($folder).Length -ne 1){throw 'Unexpected persisted data.'}
    Write-Output 'PASS missing CPU, pause boundary, 40-sample cap, clear, quiet suspension and no saved metrics'
}finally{$w.Close()}
