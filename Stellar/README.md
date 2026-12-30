# Stellar

## Desktop

Open **Desktop.cmd** from a trusted, writable local copy or use **Night.cmd** for dark floral frames. The app uses Windows PowerShell 5.1 and WPF in your existing Windows session. For optional per-user installation, read [Install and remove Stellar](Install.md). No Windows replacement or account is required.

### Gaming and accessibility

- **Ctrl+G** opens **Game Room**. Use the heart on a card to add it to Favorites across spaces. Choose **Save layout** to remember the list along with your other changes. Opening a card still requires a separate click to launch.
- **Ctrl+Shift+G** opens or refreshes **Game Room → Gear check**. Check default output and mic levels, including the separate Windows defaults for calls. Muted or zero-volume devices are highlighted. **Show names** reads the friendly names for this view. **Hide names** clears them. These are system settings. A hardware mute switch, a game or a headset can use a different route. Stellar never records sound or plays a test tone.
- Gear check also shows available physical memory, free space on the Windows drive and the primary desktop resolution and refresh rate. Desktop Hz does not measure game FPS or headset refresh. Refresh after changing devices. No continuous polling, saved report or automatic adjustments. Quiet mode suspends the check. **Sound** and **Display** request the corresponding Windows settings pages.
- Select **Temperatures** in Gear check or **Gear check** in Task Manager to move between them. A pinned temperature sample stays available while its panel remains open. Each link refreshes the destination on demand.
- **Before play** shows network and battery status. **Check shortcuts** checks local file presence only. It cannot prove that a shortcut target, protocol handler, controller or headset works. Windows buttons request the [corresponding settings pages](https://learn.microsoft.com/en-us/windows/apps/develop/launch/launch-settings). Some pages depend on the Windows build and graphics hardware. No settings are applied automatically.
- **Ctrl+Shift+H** temporarily hides the pictures in Stellar menus. Press again to show them. Other content, including labels, stays visible. **F1** opens the shortcut guide.
- Right-click a panel title for window commands. **Ctrl+Shift+Left/Right** snaps the front panel, **Ctrl+Shift+Up** maximizes and **Ctrl+Shift+Down** restores it. Use **Ctrl+Tab** or **Ctrl+Shift+Tab** to cycle visible panels. A split uses the whole space temporarily when the panels would be too narrow. Save layout to remember placements.
- In **Task Manager → Overview**, choose 10, 20 or 40 readings. In **Compare**, keep Stellar active for five readings, pin a baseline and change one thing. The next five fresh samples form the first comparison. The recent median then rolls forward. CPU differences are in percentage points. Clear the baseline or exit to forget it. This measures computer load, not frame times.
- If you already installed a prior version, see [update and undo](Install.md) before using the new copy. Portable use needs no installation.

- Use **Ctrl+F** to search all spaces in Start. Enter or a click selects a card. Nothing starts until you explicitly choose **Launch** or **Launch quietly**. The second option pauses and minimizes Stellar after a successful request. A handoff does not confirm that a game has finished loading. Resume on the taskbar when finished.
- Launch buttons require an exact profile and label match in your trusted local **Local.json**, using the launcher's supported manual application targets. Add display labels to **Desktop.local.json**. Only use your own reviewed files and shortcuts. Unmatched labels remain previews. Places use the separate Windows links. Each launch requests one app. Sign-in items and the separate launcher's automatic close preference do not apply here.
- **Ctrl+T** opens Stellar Task Manager. **Overview** separates whole-PC CPU and physical RAM from Stellar host CPU and private memory. Charts show the last 40 readings. **Top processes → Read snapshot** measures one short interval on demand. Sort by CPU, working set or name, filter locally and clear the results. The list shows at most twelve matches and never closes Windows processes. Reading names can reveal private information on screen. No process list is saved.
- Open **Settings → Interface size** for 90%, 100%, 110%, 125% or 150%. Use **Ctrl + plus**, **Ctrl + minus** or **Ctrl+0** to reset the size. Choose **Save layout** to remember it. Small windows limit the effective zoom to keep controls reachable. The taskbar can wrap, panels scroll, and portraits move behind the controls when space is tight.

### Everyday controls

Use **Quiet** on the taskbar, Settings, or **Ctrl+Shift+Q** to pause the clock, automatic status refresh, host charts, petals and opening fades. The calendar and manual **Refresh status** remain available. **Resume** restores live operation. Quiet is temporary and does not change the saved appearance. Hiding or minimizing the desktop also stops its periodic timer.

See the [Windows compatibility and performance checklist](Benchmarks.md) for separate desktop, system and gameplay checks.

- Select the network and battery area, choose **Start → Settings**, or press **Ctrl+I**. Network availability and Wi-Fi association are separate Windows readings. Local only means Windows reports a connection without internet. Offline means no connection reported. Missing readings show Unknown. Battery percentage and power source are separate. A missing adapter disables the Wi-Fi shortcut. Refresh status manually or wait about 20 seconds while active. Stellar does not poll websites or store these readings.
- The Windows Settings buttons request native pages. A sent request cannot confirm that a page opened. If Windows declines a request, use the fallback in the message. Changes you make inside native Windows windows are outside Stellar.
- Choose the clock or **Ctrl+K** for the calendar. Browse months, select a day, or use **Today**. This is a date viewer without appointments or sync. **Ctrl+Space** toggles Start. **Escape** dismisses Start or the frontmost Settings or Calendar panel.
- In **Explorer** or **Ctrl+E**, the top section opens Documents, Downloads, Pictures, This PC or Recycle Bin through Windows. Stellar does not list their contents, delete files or empty the bin. The collections below are local previews with grid and list views. Wallpapers change the garden theme.
- **Settings → Reduce motion** or **Ctrl+Shift+M** pauses petals and opening fades. With reduced motion off, Stellar follows the Windows animation preference. Save layout to remember this option.

- Right-click a blank part of the Stellar desktop. Under **View**, choose **Small icons**, **Medium icons**, **Large icons** or **Align to grid**. Drag to an empty cell to move a tile, or drop onto an occupied cell to swap. Turn alignment off to place tiles freely. Turning it back on snaps them to the grid. Each space keeps its own arrangement and up to six pins.
- **Refresh** or **F5** rereads the Stellar shortcut catalog (Desktop.local.json or the example). Existing space and tile names keep their locations and pins. New names take free slots. A malformed catalog leaves the current desktop intact. Refresh never scans Windows desktop folders. Right-click a tile to pin or unpin it.
- Use the flower button for Start. Choose a space, switch between preview apps or open a workspace tool. Escape dismisses Start. Drag a title strip to move Start or a preview window. Pull an edge or corner to resize. Double-click the title or use the square button to maximize or restore. Minimized windows return through their taskbar buttons. Use the flower button to reopen Start.
- **Save layout** on the desktop menu remembers the current icon settings and the positions, sizes and maximize choices of adjusted panels. Reopening a panel restores its saved bounds within the available workspace. The ornaments follow the edges and the Stellar taskbar stays accessible. Closing without saving discards changes.
- The clock refreshes every two seconds. Task Manager overview readings refresh while the panel is visible and Stellar is active. Petals pause when the window is inactive or minimized.

- Choose **Arrange** to change the garden, taskbar edge and alignment, icon size, petal motion, first space and whether Start opens with Stellar. This never registers a Windows startup item. Automatic petals rest after about 12 seconds without input. Click the setting to cycle through off, continuous while active and auto.
- Changes are temporary until **Save layout** writes Desktop.layout.json beside the entry point. **Reset layout** followed by **Confirm reset** removes the saved layout and restores defaults. Closing without saving discards session changes. If a saved layout is unfamiliar, incompatible or externally edited, move it aside before starting a new layout.

### Temperatures and throttling

Use **Ctrl+Shift+T** in Stellar to go straight to temperatures. Press it again to refresh. This shortcut stays inside Stellar, respects Quiet mode and never starts the administrator connection. Opening and closing another Stellar tool keeps the comparison intact.

Press **Ctrl+T → Show temperatures** inside Stellar. This leaves the native Windows Task Manager unchanged. The first supported NVIDIA device supplies temperature, utilization, power and used video memory through the installed system driver. Opening the panel reads once. Refresh on demand or choose Live for roughly six-second intervals while Stellar is active. Switch between °C and °F or reset the observed peaks without polling again. Leaving the page, minimizing, closing or entering Quiet mode ends the session. No sensor file or service is created.

With Alienware Command Center in the standard location, **Connect CPU + fans (admin)** optionally asks Windows to run a separate Windows PowerShell reader. Only that button requests approval. The reader queries Dell thermal information for CPU, fallback GPU and fan speed. A local pipe takes a fixed read request and returns numbers only. It times out after 30 seconds without requests or at ten minutes. Reconnect manually if needed. Unsupported sensors stay unavailable. The desktop does not require this access.

**Throttle target** opens the installed Alienware app. Look under **Settings → Performance → TCC Offset** on supported models. This controls when the processor starts slowing down. The temperature beside that slider is a target, separate from the current reading. Spikes can occur, and lowering the target may reduce frame rate. Review game-specific profiles if behavior changes at launch. Stellar makes no Windows thermal, power or fan changes.

For a quick before-and-after comparison choose **Pin sample**, leave the panel open, then **Refresh** when you return. Change shows the signed difference from the pinned reading. GPU load uses percentage points (pp). Hover over a change to see its starting value, or over Peak for the time of that sample. Reset peaks keeps the pin. Unpin removes the comparison. Live pauses while another application is active, so this cannot measure spikes while you are away. When the CPU reader exits, its readings and peaks disappear. An explicitly pinned CPU reference stays in memory until you unpin or leave the panel. Reconnect manually to compare a fresh CPU reading.

The sample catalog is Desktop.example.json. For a personal copy outside the repository, use Desktop.local.json with the same profile names and label structure. Up to eight spaces and 24 items per space are supported. No app paths, arguments or secrets are needed. Keep the catalog and saved layout private.

### Flowers and night mode

When a panel needs scrolling, drag the flower on the slider, click an arrow or use the mouse wheel. The scrollbar, rounded tooltips and menu dividers follow the current colors. The scrollbar hides when the content fits.

Use **Arrange → Appearance**. The moon or sun on the desktop also switches the whole Stellar preview between light and dark. Dark mode dims pictures and the garden without editing the files. The colors of Windows and other apps stay unchanged.

- **Black borders** applies to every Stellar frame and clears individual border choices. Right-click a frame, the taskbar or the top toolbar for **Black border**, **Theme border** or **Match all borders**. Each app card has its own override within its space.
- **Flowers** adds a decorative edge around Start, Explorer, Task Manager, Personalize, app previews and the taskbar. **Raised** adds shading, satin highlights, pearls and a detailed canopy. Turning on Raised enables Flowers. Turn off Raised for flat flowers, or turn off Flowers for plain frames. Petal motion has a separate control.
- The ornaments sit outside the panel and ignore pointer input. Drag windows by the title strip as usual. All of these options follow **Save layout** and **Reset layout**.
- For a temporary raised preview, pass `-PreviewFlowers` or `-PreviewNight` to Desktop.ps1. Both start with the Start menu open. The night preview also selects dark mode and black frames. Either works with `-PreviewPicture`. Close without saving to discard the preview choices.

### Picture backgrounds

Use **Picture → Choose image** in Start, Explorer, Task Manager, Personalize or any app preview. App pictures belong to the selected space and app. In Explorer, **Only Home**, **Only Apps** or **Only Wallpapers** assigns a separate picture to that tab. **Use on all Explorer tabs** replaces the tab choices. **Use on all menus** replaces all individual choices with one shared picture. Both changes stay in memory until you save.

- **Portrait on left** and **Portrait on right** leave room for controls. **Fill** crops to cover the panel. **Fit** shows the whole picture behind the controls. Choose 40%, 70% or 100% strength. A light layer keeps labels readable.
- **Remove here** hides a shared image in the current view. **Use default** removes an override. **Clear shared image** keeps individual choices. **Save layout** remembers local paths and settings alongside the rest of the layout. No image is copied. If a file moves, choose it again.
- Choose an ordinary file on a fixed local drive. PNG, JPEG, BMP, GIF and TIFF are supported, with other formats depending on installed Windows codecs. The first frame is used. Files over 128 MiB or 120 megapixels, network paths and linked or offline files are excluded.
- To try a picture in all menus at startup, pass an absolute local path to the optional `-PreviewPicture` parameter of Desktop.ps1. This opens Explorer. Close without saving to keep previous choices.

### Separate launcher

The separate launcher runs on an existing official Windows installation. Explorer remains the shell. The optional desktop installer does not add a service, scheduled task, driver or Windows image.

## Preview

Double-click **Open.cmd** from a trusted local folder in your existing Windows desktop session. It opens the launcher directly with Windows PowerShell in noninteractive mode. The default is example.json. For a private layout, put Local.json next to Open.cmd in a separate local copy outside the repository. Keep the files on a local disk. This entry point only opens a view. No account, network connection, credential, startup registration or configuration write is needed by Stellar. Close the window or press Escape to exit.

Windows sign-in, locking, elevation, recovery and application authentication remain under their existing controls. A manual click hands the target to the normal Windows shell. Its application, protocol handler or shortcut may have its own sign-in, connectivity or permission requirements. Use trusted local shortcuts. A shortcut can refer to another destination. No automatic logon or password storage is provided.

Use Windows PowerShell 5.1 in an STA session in this folder, as an ordinary user. Keep the reviewed source together in a stable local directory. The launcher compiles the included C# sources in memory using the installed .NET Framework. Respect the computer's execution policy. Start a new session after updating source.

~~~powershell
.\Stellar.ps1
.\Stellar.ps1 -Action Open -Profile Create
~~~

The default action is Plan. Open displays a window. Selecting a tab only changes the view. Clicking a tile opens its target. Escape closes the window.

To preview a private JSON file elsewhere, pass its full path via `-PreviewSettings` with Plan or Open. Preview files cannot be applied by that parameter. Start from [example.json](example.json). Keep local settings and reports outside the checkout.

## Choose a profile

- Set Desktop to true to request one desktop shortcut to the selected launcher profile. The example requests this only when explicitly applied.
- Name up to eight profiles with a six-digit hex Color and up to 24 Apps each. Give each item a Label and a Target. Use distinct labels and targets within a profile.
- Place tiles accept @Documents, @Desktop, @Music, @Pictures and @Startup. The last opens Windows startup settings for manual review. Changes you make inside Windows settings are outside the rollback record.
- Local applications accept absolute paths to trusted .exe files or existing .lnk shortcuts. JSON backslashes must be doubled. Manual tiles also support numeric steam://rungameid/ identifiers and shell:AppsFolder identifiers for packaged apps. Open validates syntax, then checks local files only on click. A missing application leaves the other tiles available. Plan and Apply still validate every file.
- Optional `"CloseAfterLaunch": true` closes the launcher after a successful shell handoff. A failed request leaves it open. Handoff cannot confirm that the application finished loading. This option defaults to false.
- Add `"SignIn": true` only to individual trusted executables you want to start at logon. No arguments are passed. Check existing startup entries to avoid duplicates. A profile can omit optional apps without uninstalling them.
- Compress is a list of explicit paths relative to the user profile, for example `"Documents\\Archive\\Sample.txt"`. Only ordinary local NTFS data files under Documents or Downloads with extensions txt, log, csv, json or xml and sizes from 64 KiB to 512 MiB qualify. No directory recursion. Choose closed, inactive files with backups. Avoid synced directories and application-managed data. Savings depend on contents. Keep enough free space for decompression.

## Apply and undo

For a deliberate deployment, keep the reviewed configuration at `$env:LOCALAPPDATA\Stellar\settings.json`. Without that file, the example is used. Review Plan after any changes and before Apply.

~~~powershell
.\Stellar.ps1 -Action Plan -Profile Everyday
.\Stellar.ps1 -Action Apply -Profile Everyday
.\Stellar.ps1 -Action Status
.\Stellar.ps1 -Action Rollback
~~~

One applied profile at a time. Switching tabs never alters sign-in. Roll back before applying another profile. Apply creates only the requested current-user shortcuts and toggles native NTFS compression for the selected data. It refuses occupied destinations. Existing startup entries remain under Windows control. No security settings, services, runtime packages, updates, boot settings or registry entries are modified by the prototype.

The local rollback.json records shortcut hashes, file identities and prior size measurements before each change. Keep the record until rollback completes. Failed apply attempts trigger recovery. After an interruption, check Status and use Rollback. Changed shortcuts and replaced files are left for review. Move a changed shortcut aside or restore the original file to its original location, then retry. Rollback restores compression state, not previous file contents. It cannot stop a program already running. The settings file and local state directory are retained. No-gain compression is reverted immediately. Reported size differences use GetCompressedFileSizeW on data files and exclude metadata, cluster rounding for plain files and shortcut overhead.

## Compatibility

Use the [no-USB keep-apps preflight](Preflight.md) for a private evidence checklist, stop reasons and recovery plan. The offline evaluator accepts a review record and has no install action.

[Readiness.ps1](Readiness.ps1) reports a small local baseline. Its English TPM name match is only a hint. It never starts Setup. Do not post the output publicly. With `-ScanCode` it only decodes a supplied eight-digit hexadecimal compatibility result. Neither mode certifies an upgrade.

For a future upgrade without a USB drive, check [Windows Update eligibility](https://support.microsoft.com/en-us/windows/ways-to-install-windows-11-e0edbbfb-cfc5-4011-868b-2ce77ac7c70e) and manufacturer support first. Resolve device errors, verify recovery and backups, and respect safeguard holds. If appropriate, [mount official media](https://www.microsoft.com/en-us/software-download/windows11) from inside the running OS. Match architecture, language and edition. A separate [Setup compatibility scan](https://learn.microsoft.com/en-us/windows-hardware/manufacture/desktop/windows-setup-command-line-options?view=windows-11#compat) can write setup logs. Review any warnings locally. Stop if **Keep personal files and apps** is unavailable or a required app would be removed. Test peripherals, graphics, communication, sign-in and recovery on a restorable copy before committing to migration.

For present devices reporting [Code 28](https://learn.microsoft.com/en-us/windows-hardware/drivers/install/cm-prob-failed-install), the local baseline separates no compatible driver (C0000490), other reported status values and unavailable details. A missing or zero status stays unknown. These counts describe the current installation. They cannot establish which devices are in use, whether a target OS has a driver or whether Setup will retain apps. No device names or IDs are returned.

## Checks

The hosted local-session checks open the launcher with synthetic settings, inspect the first form, switch tabs, capture manual launch requests without executing targets and compare file snapshots. The source guards check for known account, prompt, policy and network APIs. The runner does not simulate an Internet outage or certify external applications. Form and tab timings exclude compilation and process startup. A separate fresh Open.cmd measurement includes shell startup, compilation and polling until the first detected window. Private memory is the hosting shell's private allocation at detection. Neither measure represents game performance.

The branch workflow uses a standard hosted Windows runner, read-only repository access and synthetic fixtures. It builds the form without displaying it and exercises shortcut creation, file compression and rollback in isolated folders. It does not launch test apps, sign in, restart, install an OS or validate physical hardware.
