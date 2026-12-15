#requires -Version 5.1
[CmdletBinding()]
param(
    [ValidateSet('Plan','Open','Apply','Rollback','Status')]
    [string] $Action = 'Plan',
    [string] $Profile,
    [string] $PreviewSettings
)
$ErrorActionPreference = 'Stop'
if ($PSVersionTable.PSEdition -ne 'Desktop') { throw 'Use Windows PowerShell 5.1.' }
if ([Threading.Thread]::CurrentThread.ApartmentState -ne 'STA') { throw 'Use an STA session.' }
if (-not ('Stellar.Session' -as [type])) {
    $sources = 'Storage.cs','Session.cs','Desktop.cs' | ForEach-Object { Join-Path $PSScriptRoot $_ }
    Add-Type -Path $sources -ReferencedAssemblies System.Windows.Forms,System.Drawing,System.Web.Extensions,Microsoft.CSharp,System.Core,System
}
$session = [Stellar.Session]::ForUser($PSCommandPath)
$session.Run($Action, $Profile, $PreviewSettings)
