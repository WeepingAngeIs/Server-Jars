# Snapshot only. No hardware or media readers.
$ErrorActionPreference = 'Stop'
$project = Split-Path $PSScriptRoot
$preflight = Join-Path $project 'Preflight.ps1'
$empty = Import-PowerShellDataFile -LiteralPath (Join-Path $project 'Preflight.example.psd1')
$sample = @{
    InstalledEdition = 'Professional'
    InstalledLanguage = 'fr-FR'
    InstalledArchitecture = 'x64'
    InstalledBuild = '19045.1234'
    SourceEdition = 'Professional'
    SourceLanguage = 'fr-FR'
    SourceArchitecture = 'x64'
    SourceBuild = '26100.1234'
    SourceIndex = '3'
    MicrosoftSha256 = 'ab' * 32
    MediaSha256 = 'AB' * 32
    OfficialSupportedImage = $true
    EligibilityConfirmed = $true
    NoSafeguardHold = $true
    BackupCurrent = $true
    RestoreTested = $true
    RecoveryAccessible = $true
    EncryptionRecovery = 'KeyAccessVerified'
    LocalSignInVerified = $true
    TargetDriversVerified = $true
    CriticalWorkflowsVerified = $true
    EvidenceReviewedOn = (Get-Date).ToString('yyyy-MM-dd',[Globalization.CultureInfo]::InvariantCulture)
    StartedInsideWindows = $true
    ScanCode = '0xc1900210'
    RetentionChoice = 'Keep personal files and apps'
    NoRequiredRemovals = $true
}

function Assert-Decision($record, $reason) {
    $result = & $preflight -Evidence $record
    if ($result.MigrationProven -ne $false -or $result.InstallAuthorized -ne $false -or
        $result.StopCount -ne $result.StopReasons.Count) { throw 'Invalid decision contract.' }
    if ($reason) {
        if ($result.Decision -ne 'STOP' -or $result.StopReasons -notcontains $reason) {
            throw "Missing stop for $reason."
        }
    } elseif ($result.Decision -ne 'HUMAN_REVIEW_ONLY' -or $result.StopCount -ne 0) {
        throw "Unexpected outcome for a complete record. $($result.StopReasons -join ', ')"
    }
}
Assert-Decision $empty 'SourceEdition'
Assert-Decision $null 'BackupCurrent'
Assert-Decision $sample $null
$clear = $sample.Clone()
$clear.EncryptionRecovery = 'ConfirmedUnencrypted'
Assert-Decision $clear $null
Write-Output 'PASS empty evidence stops and complete evidence only reaches human review'
if ($empty.Count -ne $sample.Count) { throw 'Template field count changed.' }
foreach ($field in $sample.Keys) {
    if (!$empty.ContainsKey($field)) { throw "Template missing $field" }
    $test = $sample.Clone()
    $test.Remove($field)
    Assert-Decision $test $field
}
Write-Output "PASS all $($sample.Count) individual omissions stop"

$cases = @(
    ,@('SourceEdition','Core','EditionMismatch')
    ,@('SourceLanguage','fr-CA','LanguageMismatch')
    ,@('SourceArchitecture','arm64','ArchitectureMismatch')
    ,@('SourceBuild','19045.9999','SourceBuild')
    ,@('SourceIndex','0','SourceIndex')
    ,@('SourceLanguage','unknown','SourceLanguage')
    ,@('MediaSha256',('01' * 32),'MediaHashMismatch')
    ,@('MediaSha256','truncated','MediaSha256')
    ,@('EvidenceReviewedOn','2000-01-01','EvidenceReviewedOn')
    ,@('EvidenceReviewedOn','2999-01-01','EvidenceReviewedOn')
    ,@('BackupCurrent','true','BackupCurrent')
    ,@('RestoreTested',$false,'RestoreTested')
    ,@('RecoveryAccessible',$false,'RecoveryAccessible')
    ,@('EncryptionRecovery','Unknown','EncryptionRecovery')
    ,@('TargetDriversVerified',$false,'TargetDriversVerified')
    ,@('NoSafeguardHold',$false,'NoSafeguardHold')
    ,@('StartedInsideWindows',$false,'StartedInsideWindows')
    ,@('RetentionChoice','Keep personal files only','RetentionChoice')
    ,@('RetentionChoice','Nothing','RetentionChoice')
    ,@('RetentionChoice','Unavailable','RetentionChoice')
    ,@('NoRequiredRemovals',$false,'NoRequiredRemovals')
    ,@('ScanCode','C1900204','ScanCode')
    ,@('ScanCode','C1900208','ScanCode')
    ,@('ScanCode','00000000','ScanCode')
)
if ($cases.Count -ne 24) { throw 'Expected 24 distinct negative scenarios.' }
foreach ($case in $cases) {
    if ($case.Count -ne 3) { throw 'Malformed negative scenario.' }
    $test = $sample.Clone()
    $test[$case[0]] = $case[1]
    Assert-Decision $test $case[2]
}
Write-Output "PASS $($cases.Count) mismatches, unsafe retention choices and unresolved evidence stop"
$partial = @{ ScanCode='C1900210'; SourceEdition='PrivatePlaceholder' }
$report = & $preflight -Evidence $partial
if ($report.Decision -ne 'STOP' -or $report.StopCount -lt 3 -or
    ($report | ConvertTo-Json) -match 'PrivatePlaceholder') { throw 'Partial review did not fail privately.' }
Write-Output 'PASS a clean scan cannot authorize migration or reveal input values'
