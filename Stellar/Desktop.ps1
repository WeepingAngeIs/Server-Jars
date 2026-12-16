#requires -Version 5.1
$ErrorActionPreference = 'Stop'
if ($PSVersionTable.PSEdition -ne 'Desktop' -or [Threading.Thread]::CurrentThread.ApartmentState -ne 'STA') {
    throw 'Open Desktop.cmd with Windows PowerShell 5.1.'
}
. (Join-Path $PSScriptRoot 'Workspace.Types.ps1')
$view = [Stellar.Workspace]::new($PSScriptRoot)
[void]$view.ShowDialog()
