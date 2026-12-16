# Hosted, synthetic, ordinary windows only. No game targets or system settings.
$ErrorActionPreference = 'Stop'
if ($env:GITHUB_ACTIONS -ne 'true') { throw 'Use the isolated hosted job.' }
$project = Split-Path $PSScriptRoot
$stage = Join-Path $env:RUNNER_TEMP ('Stellar desktop ' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $stage | Out-Null
foreach ($item in 'Desktop.cmd','Desktop.ps1','Workspace.Types.ps1','Workspace.cs','Landscape.cs','Layout.cs','Desktop.example.json') {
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

if ((Get-FileHash -LiteralPath $example).Hash -ne $hash -or (Get-ChildItem -LiteralPath $stage -Force).Count -ne 7) {
    throw 'Unexpected changes after clean desktop exit.'
}
Write-Output "PASS fresh Desktop.cmd to detected window $($watch.ElapsedMilliseconds) ms, shell private memory $privateMiB MiB, clean exit"
