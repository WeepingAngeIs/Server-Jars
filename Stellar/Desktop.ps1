#requires -Version 5.1
param([string] $PreviewPicture, [switch] $PreviewFlowers, [switch] $PreviewNight)
$ErrorActionPreference = 'Stop'
if ($PSVersionTable.PSEdition -ne 'Desktop' -or [Threading.Thread]::CurrentThread.ApartmentState -ne 'STA') {
    throw 'Open Desktop.cmd with Windows PowerShell 5.1.'
}
. (Join-Path $PSScriptRoot 'Workspace.Types.ps1')
$view = [Stellar.Workspace]::new($PSScriptRoot)
if ($PreviewPicture) { $view.PreviewPicture($PreviewPicture) }
if ($PreviewFlowers -or $PreviewNight) { $view.PreviewFrame($PreviewNight.IsPresent) }
[void]$view.ShowDialog()
