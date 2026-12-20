# Stellar for Windows

Stellar runs in an ordinary window inside your current Windows session. Windows, Explorer, drivers, updates, sign-in and startup stay in place. No new account or internet connection is needed for Stellar. Individual games and apps keep their own requirements.

## Try it first

1. Extract the whole trusted ZIP into a writable local folder. Keep personal copies private. Do not run the app from inside a ZIP.
2. Double-click **Night.cmd** for the flower-framed dark preview. **Desktop.cmd** opens your regular saved layout. **Open.cmd** opens the separate application launcher.
3. Close the window to exit. Select **Save layout** only when you want to keep choices. The Night shortcut applies temporary appearance overrides each time. Use the ordinary desktop shortcut to see your saved appearance.

Use a standard user session with Windows PowerShell 5.1 and the Windows desktop libraries. If your computer blocks a file or script, stop and review its origin and your Windows policy. The installer does not request elevation, bypass policy or install prerequisites.

## Optional installation for your account

**Install.cmd** creates a fresh copy under `%LOCALAPPDATA%\Stellar Desktop` and three shortcuts in your personal Start menu under **Stellar**. Run it only when you want these changes. To review the destinations first, open Windows PowerShell in the extracted folder and run `.\Install.ps1 -Action Plan`. This review writes nothing.

Only the files listed by `.\Install.ps1 -Action Files` and any adjacent **Desktop.local.json**, **Desktop.layout.json** and **Local.json** are copied. These optional files contain your personal desktop catalog, layout and launcher catalog. A picture or application referenced by a path stays in its original location. Do not share a personalized ZIP or the installed folder. The two copies have independent settings after installation.

Search Start for **Stellar**, **Stellar Night** or **Stellar Launcher**. No game, background service or app runs automatically. Installation leaves existing copies alone. If either destination is already in use, the installer stops. Redirected, linked, offline or cross-volume layouts may need portable mode.

## Update an installed copy

Close Stellar and its launcher. Extract the new trusted package to a separate folder. Open a terminal in that extracted folder. Double-clicking **Install.cmd** still requests a fresh installation and leaves an existing installation alone.

| Goal | Command |
| --- | --- |
| Review a first installation | `.\Install.cmd plan` |
| Review the update without writing files | `.\Install.cmd plan-update` |
| Install the update and archive the old version | `.\Install.cmd update` |
| Review the previous version without writing files | `.\Install.cmd plan-undo` |
| Restore the previous version and its saved preferences | `.\Install.cmd undo` |

Updates work with the original desktop installer and this version. They keep the existing Start links and copy your installed catalogs and layout exactly. A setting you never saved stays absent. The new package's personal JSON files are ignored during update. If you only use portable mode, open the new copy directly and keep your old folder.

The update checks the installed program and shortcuts, stages the new copy and verifies it before changing folders. The previous copy stays in a uniquely named **Stellar Desktop - previous** folder in local app data. Undo brings back that complete copy. It saves the more recent app and preferences in a **Stellar Desktop - undone** folder. Both operations show the archive location. Keep the archives private and intact.

If activation fails, the installer attempts to restore the prior folder without overwriting anything. A power loss or an occupied destination can interrupt that recovery. Keep all folders and review the displayed archive location before retrying. The receipt detects changes to recorded files. Obtain the package from a trusted source.

## Remove

1. Close Stellar and its launcher. Double-click **Uninstall.cmd** in the extracted copy or the installation folder. It verifies the expected files, checksums and shortcuts. An unknown item, link, missing file or altered program stops removal for review.
2. The active copy and Start menu shortcuts move together to a uniquely named **Stellar Desktop - removed** folder under `%LOCALAPPDATA%`. The final location is displayed. This preserves your settings and does not reclaim disk space. Your portable copy and independent launcher state remain unchanged.
3. To reinstall, extract a fresh trusted package. If desired, copy only the three personal JSON files from the retired folder into the new extracted folder after checking for existing preferences. Run **Install.cmd**. Old archives stay intact.

If copying fails before activation, private staging folders may remain in local app data. Keep them for review. Installing or removing the desktop never performs the separate launcher's optional profile changes or rolls back earlier changes made by that tool.
