# Stellar · Keep personal files and apps

**STOP** until all evidence has been reviewed. The most favorable result is **HUMAN_REVIEW_ONLY**. The checker cannot approve an installation, guarantee retention, inspect a disk image, change the PC or run Setup.

## Two routes without a USB drive

Microsoft recommends waiting for an [upgrade offer in Windows Update](https://support.microsoft.com/en-us/windows/ways-to-install-windows-11-e0edbbfb-cfc5-4011-868b-2ce77ac7c70e). Check eligibility and [safeguard holds](https://learn.microsoft.com/windows/deployment/update/safeguard-holds). Investigate a missing offer. Never use installation media to sidestep a hold.

The checker covers the second route only, an in-place upgrade from Windows 10 22H2 Home or Pro to the corresponding Windows 11 edition using [official installation media](https://www.microsoft.com/en-us/software-download/windows11). It assumes a mounted ISO opened **inside running Windows**. Booting from installation media can erase the installation. A Windows Update offer cannot substitute for image details in this report. Other editions and special variants are outside this prototype.

## Use the offline report

Keep a private copy of [Preflight.example.psd1](Preflight.example.psd1) outside the checkout. Leave missing facts as `$null`. Use the values below only when supported by independent evidence. Keep review notes privately. Never enter recovery keys, credentials, personal paths or logs. Run from this source folder in Windows PowerShell 5.1 with the private file path in `$recordPath`.

~~~powershell
$record = Import-PowerShellDataFile -LiteralPath $recordPath -ErrorAction Stop
$result = .\Preflight.ps1 -Evidence $record
$result.Decision
$result.StopReasons
~~~

An unreadable file, import error, absent result or any STOP means stop. The record is a reviewer attestation. The script checks fields against one another and cannot authenticate the reviewer, the source or the backup. Its deliberately conservative evidence requirements are Stellar review criteria. They do not define Microsoft's minimum requirements.

## Evidence checklist

Use a single PC, backup set and target image for one review. Start fresh if the machine, media, backup or drivers change. Use actual Boolean `$true` for each confirmed flag. A string saying true is rejected.

1. **Installed system.** Record InstalledEdition (Core or Professional), InstalledLanguage (system default UI culture tag), InstalledArchitecture (x64 or arm64) and InstalledBuild (19045 plus revision, as text). Do not substitute a keyboard layout, account preference or process architecture.
2. **Exact source.** After separate authorization for media handling, compare the Microsoft-published SHA-256 for the exact download with its computed SHA-256. Record MicrosoftSha256 and MediaSha256. Verify the selected image inside the multi-edition source. Record SourceIndex as positive decimal text, SourceBuild as build.revision, SourceEdition, SourceLanguage and SourceArchitecture. The three paired fields must match. Verify the exact release, support, channel and image selection before confirming OfficialSupportedImage. A build number by itself cannot prove support. See [upgrade paths](https://learn.microsoft.com/en-us/windows/deployment/upgrade/windows-upgrade-paths) and [system UI language and Setup choices](https://learn.microsoft.com/en-us/windows-hardware/manufacture/desktop/windows-setup-command-line-options?view=windows-11#auto).
3. **Eligibility.** Confirm EligibilityConfirmed and NoSafeguardHold using current checks for the target release. Old indicators, TPM presence or free disk space alone cannot establish eligibility.
4. **Recovery.** Confirm BackupCurrent for an independent current copy including system, apps and data. Confirm RestoreTested after a successful recovery rehearsal on a separate destination. Verify RecoveryAccessible and LocalSignInVerified without relying on a functioning remote session. Record EncryptionRecovery as ConfirmedUnencrypted or KeyAccessVerified after establishing encryption status and, where needed, [independent access to the recovery key](https://support.microsoft.com/en-us/windows/find-your-bitlocker-recovery-key-6b71ad27-0b89-ea08-f143-056f5ab347d6). Partition presence and sync alone cannot demonstrate recovery.
5. **Devices and workloads.** Confirm TargetDriversVerified and CriticalWorkflowsVerified after testing the target on a restorable copy with required hardware. Check signed drivers, login, storage, graphics, audio, USB, network, remote reconnect and required apps. Document every unresolved regression.
6. **Exact Setup outcome.** A separately authorized [compatibility scan](https://learn.microsoft.com/en-us/windows-hardware/manufacture/desktop/windows-setup-command-line-options?view=windows-11#compat) can write logs. Record ScanCode from the same upgrade path. Only C1900210 with optional 0x prefix clears this field. Confirm StartedInsideWindows. Check the final review screen before Install. Record RetentionChoice as 'Keep personal files and apps' only if available and selected. Confirm NoRequiredRemovals after reviewing warnings. Cancel for missing, disabled or different choices, a blocked app or unexpected removal. Do not click Install as part of preflight.
7. **Review date.** EvidenceReviewedOn is the local date (yyyy-MM-dd) when every item was rechecked together. This is a same-day review rule for this report. An older backup still needs a current content and restore check. Never refresh just the date.

## Recovery plan

Before making changes, confirm that the independent restore works even if the OS cannot start. A no-USB upgrade does not guarantee a no-USB recovery. Stop before installation if that fallback is unavailable. After a separately authorized upgrade, verify app and file retention immediately, keep a copy of any new work and preserve Windows.old and $Windows.~BT. [Go back](https://support.microsoft.com/en-us/windows/deployment/install-upgrade/go-back-to-the-previous-version-of-windows) is usually available for ten days and may remove later apps, drivers and settings. If unavailable, use the tested [independent recovery plan](https://support.microsoft.com/en-us/windows/experience/backup-recovery/recovery-options-in-windows). Restoring an image can overwrite newer data and needs its own decision. Stellar's shortcut and compression rollback does not restore Windows.
