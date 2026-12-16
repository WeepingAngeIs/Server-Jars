#requires -Version 5.1
$ErrorActionPreference = 'Stop'
$project = Split-Path $PSScriptRoot
$entry = Join-Path $project 'Stellar.ps1'
$fixture = Join-Path ([IO.Path]::GetTempPath()) ('Stellar-' + [guid]::NewGuid().ToString('N'))
$sources = 'Storage.cs','Session.cs','Desktop.cs','tests\Checks.cs','tests\LocalChecks.cs' | ForEach-Object { Join-Path $project $_ }
Add-Type -Path $sources -ReferencedAssemblies System.Windows.Forms,System.Drawing,System.Web.Extensions,Microsoft.CSharp,System.Core,System
& (Join-Path $PSScriptRoot 'BoundaryChecks.ps1')
[Stellar.LocalChecks]::Run((Join-Path $fixture 'Local'),$entry)
[Stellar.Checks]::Run($fixture,$entry)
$reader = Join-Path $project 'Readiness.ps1'
$results = foreach ($code in '0xc1900210','C1900208','C1900204','C1900200','C190020E','FFFFFFFF') {
    & $reader -ScanCode $code
}
if ($results.Count -ne 6 -or ($results | Where-Object MigrationProven) -or
    @($results.Finding | Select-Object -Unique).Count -ne 6 -or $results[0].Code -ne 'C1900210') {
    throw 'Unexpected scan interpretation.'
}
Write-Output 'PASS six synthetic scan outcomes remain unverified'
& (Join-Path $PSScriptRoot 'ReadinessChecks.ps1')
& (Join-Path $PSScriptRoot 'PreflightChecks.ps1')
