#requires -Version 5.1
$ErrorActionPreference = 'Stop'
$project = Split-Path $PSScriptRoot
$entry = Join-Path $project 'Stellar.ps1'
$fixture = Join-Path ([IO.Path]::GetTempPath()) ('Stellar-' + [guid]::NewGuid().ToString('N'))
$sources = 'Storage.cs','Session.cs','Desktop.cs','tests\Checks.cs' | ForEach-Object { Join-Path $project $_ }
Add-Type -Path $sources -ReferencedAssemblies System.Windows.Forms,System.Drawing,System.Web.Extensions,Microsoft.CSharp,System.Core,System
[Stellar.Checks]::Run($fixture,$entry)
