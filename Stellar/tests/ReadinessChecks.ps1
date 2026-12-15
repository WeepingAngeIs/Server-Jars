# Synthetic providers shadow the local readers only within this test script.
$ErrorActionPreference = 'Stop'
$reader = Join-Path (Split-Path $PSScriptRoot) 'Readiness.ps1'
function Get-CimInstance {
    param($ClassName, $Filter)
    switch ($ClassName) {
        'Win32_OperatingSystem' { [pscustomobject]@{ SystemDrive='Fixture'; OSArchitecture='Example' } }
        'Win32_LogicalDisk' { [pscustomobject]@{ FreeSpace=8GB } }
        'Win32_PnPEntity' {
            if ($Filter -ne 'Present = TRUE') { throw 'Missing presence filter.' }
            $rows
        }
        default { throw 'Unexpected provider.' }
    }
}
function Get-ItemProperty {
    param($Path, $ErrorAction)
    [pscustomobject]@{ EditionID='Example'; CurrentBuild='0'; UBR=1; InstallLanguage='0000'; UEFISecureBootEnabled=1 }
}
function Get-PnpDeviceProperty {
    param($InstanceId, $KeyName, $ErrorAction)
    if ($KeyName -ne 'DEVPKEY_Device_ProblemStatus') { throw 'Unexpected key.' }
    $calls.Add($InstanceId)
    if ($InstanceId -eq 'FixtureDenied') { throw 'FixtureDenied' }
    [pscustomobject]@{ Data=$values[$InstanceId] }
}

$values = @{
    FixtureUnsigned=[Convert]::ToUInt32('C0000490',16)
    FixtureSigned=[Convert]::ToInt32('C0000490',16)
    FixtureOther=[Convert]::ToUInt32('C0000491',16)
    FixtureDenied=$null
    FixtureNull=$null
    FixtureZero=0
    FixtureMalformed='C0000490'
}
$calls = [Collections.Generic.List[string]]::new()
$rows = @(
    [pscustomobject]@{ Name='FixtureHealthy'; PNPDeviceID='FixtureHealthy'; ConfigManagerErrorCode=0 }
    [pscustomobject]@{ Name='FixtureOtherCode'; PNPDeviceID='FixtureOtherCode'; ConfigManagerErrorCode=10 }
)
$summary = & $reader
if ($summary.DevicesReportingProblems -ne 1 -or $summary.Code28Total -ne 0 -or $calls.Count -ne 0) {
    throw 'Unrelated device errors must remain separate.'
}
Write-Output 'PASS unrelated devices require no detail lookup'
foreach ($id in $values.Keys) {
    $rows += [pscustomobject]@{ Name=$id; PNPDeviceID=$id; ConfigManagerErrorCode=28 }
}
$rows += [pscustomobject]@{ Name='FixtureMissing'; PNPDeviceID=$null; ConfigManagerErrorCode=28 }
$summary = & $reader
if ($calls.Count -ne 7 -or $summary.DevicesReportingProblems -ne 9 -or $summary.Code28Total -ne 8 -or
    $summary.Code28NoCompatibleDriver -ne 2 -or $summary.Code28OtherStatus -ne 1 -or
    $summary.Code28StatusUnavailable -ne 5) { throw 'Incorrect problem status breakdown.' }
Write-Output 'PASS signed and unsigned no-match values, other status and five unavailable cases'
if ($summary.MigrationProven -ne $false -or ($summary | ConvertTo-Json) -match 'Fixture') {
    throw 'Unexpected identity or migration claim.'
}
Write-Output 'PASS summary omits device identities and preserves migration uncertainty'
