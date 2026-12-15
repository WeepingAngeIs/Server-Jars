#requires -Version 5.1
# Pure decision over a supplied review record. Never collect or execute an image.
[CmdletBinding()]
param([AllowNull()][hashtable] $Evidence)
$ErrorActionPreference = 'Stop'
if ($null -eq $Evidence) { $Evidence = @{} }
$stops = [Collections.Generic.List[string]]::new()
$today = (Get-Date).ToString('yyyy-MM-dd',[Globalization.CultureInfo]::InvariantCulture)

function Confirm-ReviewField([string] $Name) {
    if ($Evidence[$Name] -isnot [bool] -or !$Evidence[$Name]) { $stops.Add($Name) }
}
function Confirm-TextField([string] $Name, [string] $Pattern) {
    $v = $Evidence[$Name]
    if ($v -isnot [string] -or $v -notmatch $Pattern) { $stops.Add($Name) }
}
function Confirm-MatchedField([string] $Suffix, [string] $Pattern) {
    $installed = 'Installed' + $Suffix
    $source = 'Source' + $Suffix
    Confirm-TextField $installed $Pattern
    Confirm-TextField $source $Pattern
    if (!$stops.Contains($installed) -and !$stops.Contains($source) -and
        $Evidence[$installed] -ine $Evidence[$source]) {
        $stops.Add($Suffix + 'Mismatch')
    }
}

Confirm-MatchedField Edition '\A(Core|Professional)\z'
Confirm-MatchedField Architecture '\A(x64|arm64)\z'
Confirm-MatchedField Language '\A[a-z]{2,3}(-[a-z]{4})?-[a-z]{2}\z'
foreach ($side in 'InstalledLanguage','SourceLanguage') {
    if (!$stops.Contains($side)) {
        try {
            $culture = [Globalization.CultureInfo]::GetCultureInfo($Evidence[$side])
            if ($culture.IsNeutralCulture -or $culture.LCID -eq 4096) { $stops.Add($side) }
        } catch { $stops.Add($side) }
    }
}
Confirm-TextField InstalledBuild '\A19045\.[0-9]{1,6}\z'
Confirm-TextField SourceBuild '\A[1-9][0-9]{4}\.[0-9]{1,6}\z'
if (!$stops.Contains('SourceBuild') -and [int]($Evidence.SourceBuild.Split('.')[0]) -lt 22000) {
    $stops.Add('SourceBuild')
}
Confirm-TextField SourceIndex '\A[1-9][0-9]{0,3}\z'
foreach ($field in 'MicrosoftSha256','MediaSha256') {
    Confirm-TextField $field '\A[0-9a-f]{64}\z'
}
if (!$stops.Contains('MicrosoftSha256') -and !$stops.Contains('MediaSha256') -and
    $Evidence.MicrosoftSha256 -ine $Evidence.MediaSha256) { $stops.Add('MediaHashMismatch') }

foreach ($field in 'OfficialSupportedImage','EligibilityConfirmed','NoSafeguardHold',
    'BackupCurrent','RestoreTested','RecoveryAccessible','LocalSignInVerified',
    'TargetDriversVerified','CriticalWorkflowsVerified','StartedInsideWindows','NoRequiredRemovals') {
    Confirm-ReviewField $field
}
Confirm-TextField EncryptionRecovery '\A(ConfirmedUnencrypted|KeyAccessVerified)\z'
if ($Evidence.EvidenceReviewedOn -isnot [string] -or $Evidence.EvidenceReviewedOn -cne $today) {
    $stops.Add('EvidenceReviewedOn')
}
Confirm-TextField ScanCode '\A(0x)?C1900210\z'
Confirm-TextField RetentionChoice '\AKeep personal files and apps\z'

[pscustomobject]@{
    Decision = if ($stops.Count) { 'STOP' } else { 'HUMAN_REVIEW_ONLY' }
    StopCount = $stops.Count
    StopReasons = $stops.ToArray()
    MigrationProven = $false
    InstallAuthorized = $false
}
