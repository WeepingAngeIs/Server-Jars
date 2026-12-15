#requires -Version 5.1
[CmdletBinding(DefaultParameterSetName='Local')]
param(
    [Parameter(ParameterSetName='Result',Mandatory)]
    [ValidatePattern('^(0x)?[a-fA-F0-9]{8}$')]
    [string] $ScanCode
)
$ErrorActionPreference = 'Stop'
if ($PSCmdlet.ParameterSetName -eq 'Result') {
    $code = ($ScanCode -replace '^0x','').ToUpperInvariant()
    $meaning = switch ($code) {
        'C1900210' { 'Setup reported no compatibility concerns. Verify retention and device support separately.' }
        'C1900208' { 'Setup found an actionable compatibility block.' }
        'C1900204' { 'The selected migration choice is unavailable.' }
        'C1900200' { 'The device did not meet eligibility requirements.' }
        'C190020E' { 'Insufficient installation space.' }
        default    { 'Unknown result. Review the original Setup diagnostics.' }
    }
    return [pscustomobject]@{ Code=$code; Finding=$meaning; MigrationProven=$false }
}

$os = Get-CimInstance Win32_OperatingSystem
$version = Get-ItemProperty 'HKLM:\SOFTWARE\Microsoft\Windows NT\CurrentVersion'
$language = Get-ItemProperty 'HKLM:\SYSTEM\CurrentControlSet\Control\Nls\Language'
$secure = Get-ItemProperty 'HKLM:\SYSTEM\CurrentControlSet\Control\SecureBoot\State' -ErrorAction SilentlyContinue
$disk = Get-CimInstance Win32_LogicalDisk -Filter "DeviceID='$($os.SystemDrive)'"
$devices = @(Get-CimInstance Win32_PnPEntity -Filter 'Present = TRUE')
$failedInstalls = @($devices | Where-Object { $_.ConfigManagerErrorCode -eq 28 })
$noMatch = 0
$unknown = 0
foreach ($device in $failedInstalls) {
    # The problem code alone does not identify the cause. Keep the device ID local.
    try {
        if ([string]::IsNullOrWhiteSpace($device.PNPDeviceID)) { $unknown++; continue }
        $detail = Get-PnpDeviceProperty -InstanceId $device.PNPDeviceID -KeyName DEVPKEY_Device_ProblemStatus -ErrorAction Stop
        $value = $detail.Data
        if (($value -isnot [uint32] -and $value -isnot [int32]) -or $value -eq 0) {
            $unknown++
        } elseif ($value.ToString('X8') -eq 'C0000490') {
            $noMatch++
        }
    } catch {
        $unknown++
    }
}
[pscustomobject]@{
    Edition = $version.EditionID
    Build = "$($version.CurrentBuild).$($version.UBR)"
    Architecture = $os.OSArchitecture
    InstallLanguage = $language.InstallLanguage
    FreeGiB = [math]::Round($disk.FreeSpace / 1GB,1)
    SecureBootFlag = $secure.UEFISecureBootEnabled
    Tpm2Listed = [bool]($devices | Where-Object Name -Match 'Trusted Platform Module 2\.0')
    DevicesReportingProblems = @($devices | Where-Object { $_.ConfigManagerErrorCode -gt 0 }).Count
    Code28Total = $failedInstalls.Count
    Code28NoCompatibleDriver = $noMatch
    Code28OtherStatus = $failedInstalls.Count - $noMatch - $unknown
    Code28StatusUnavailable = $unknown
    MigrationProven = $false
}
