using System;
using System.Diagnostics;
using System.Runtime.InteropServices;
using System.Reflection;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Threading.Tasks;
using System.Globalization;
using System.Linq;

namespace Stellar {
    // No probes, network names, device identifiers or persistent telemetry.
    internal sealed class Readings {
        internal string Network="Unknown", Wifi="Unknown", Power="Unknown", Supply="Unknown";
        internal DateTime At;
        [StructLayout(LayoutKind.Sequential)]
        struct PowerStatus {
            public byte AC,Flags,Percent,Saver;
            public uint Remaining,Full;
        }
        [DllImport("kernel32.dll")] static extern bool GetSystemPowerStatus(out PowerStatus data);
        [DllImport("wlanapi.dll")] static extern uint WlanOpenHandle(uint version,IntPtr reserved,out uint negotiated,out IntPtr handle);
        [DllImport("wlanapi.dll")] static extern uint WlanEnumInterfaces(IntPtr handle,IntPtr reserved,out IntPtr list);
        [DllImport("wlanapi.dll")] static extern void WlanFreeMemory(IntPtr list);
        [DllImport("wlanapi.dll")] static extern uint WlanCloseHandle(IntPtr handle,IntPtr reserved);
        [StructLayout(LayoutKind.Sequential,CharSet=CharSet.Unicode)]
        struct WlanInfo {
            public Guid Id;
            [MarshalAs(UnmanagedType.ByValTStr, SizeConst=256)] public string Description;
            public int State;
        }
        static string Wireless() {
            IntPtr client,list;
            uint version;
            if(WlanOpenHandle(2,IntPtr.Zero,out version,out client)!=0)return "Unknown";
            try {
                if(WlanEnumInterfaces(client,IntPtr.Zero,out list)!=0 || list==IntPtr.Zero)return "Unknown";
                try {
                    int count=Marshal.ReadInt32(list);
                    if(count==0)return "No adapter";
                    if(count<0 || count>256)return "Unknown";
                    int size=Marshal.SizeOf(typeof(WlanInfo)), offset=Marshal.OffsetOf(typeof(WlanInfo),"State").ToInt32();
                    bool uncertain=false;
                    for(int i=0;i<count;i++){
                        int state=Marshal.ReadInt32(list,8+i*size+offset);
                        if(state==1)return "Connected";
                        if(state!=4)uncertain=true;
                    }
                    return uncertain?"Unknown":"Disconnected";
                } finally {WlanFreeMemory(list);}
            } finally {WlanCloseHandle(client,IntPtr.Zero);}
        }
        static bool Property(object network,string name){
            return (bool)network.GetType().InvokeMember(name,BindingFlags.GetProperty,null,network,null);
        }
        static string Internet(){
            var manager=Activator.CreateInstance(Type.GetTypeFromCLSID(new Guid("DCB00C01-570F-4A9B-8D69-199FDBA5723B")));
            try {
                if(Property(manager,"IsConnectedToInternet"))return "Internet";
                return Property(manager,"IsConnected")?"Local only":"Offline";
            } finally {Marshal.ReleaseComObject(manager);}
        }
        internal void Battery(int flags,int percent,int ac){
            Power=flags==255?"Unknown":(flags&128)!=0?"No battery":percent>=0&&percent<=100?percent+"%":"Unknown";
            Supply=ac==1?"Plugged in":ac==0?"Unplugged":"Unknown";
            if(flags!=255&&(flags&136)==8)Supply="Charging";
        }
        internal static Readings Capture(){
            var result=new Readings();
            try {PowerStatus s;if(GetSystemPowerStatus(out s))result.Battery(s.Flags,s.Percent,s.AC);}catch(Exception){}
            try {result.Network=Internet();}catch(Exception){}
            try {result.Wifi=Wireless();}catch(Exception){}
            result.At=DateTime.Now;
            return result;
        }
    }

    public sealed partial class Workspace {
        const string SettingsPanel="Settings", Dates="Calendar";
        Readings readings=new Readings();
        bool sampling,closed;
        int refreshTicks;
        TextBlock netLabel,netGlyph,batteryLabel,netTitle,netSub,powerTitle,powerSub,checkedAt;
        Button tray,wifiLink;
        Border charge;
        DateTime month=new DateTime(DateTime.Today.Year,DateTime.Today.Month,1), selected=DateTime.Today;
        static readonly string[] locations={"Documents","Downloads","Pictures","This PC","Recycle Bin"};
        static readonly string[] settings={"Windows Settings","Network","Wi-Fi","Power","Sound","Display","Date and time"};
        internal static string Destination(string item){
            switch(item){
                case "Documents":return "shell:Personal";
                case "Downloads":return "shell:Downloads";
                case "Pictures":return "shell:My Pictures";
                case "This PC":return "shell:MyComputerFolder";
                case "Recycle Bin":return "shell:RecycleBinFolder";
                case "Windows Settings":return "ms-settings:";
                case "Network":return "ms-settings:network-status";
                case "Wi-Fi":return "ms-settings:network-wifi";
                case "Power":return "ms-settings:powersleep";
                case "Sound":return "ms-settings:sound";
                case "Volume mixer":return "ms-settings:apps-volume";
                case "Game Mode":return "ms-settings:gaming-gamemode";
                case "Graphics":return "ms-settings:display-advancedgraphics";
                case "Display":return "ms-settings:display";
                case "Date and time":return "ms-settings:dateandtime";
                default:return null;
            }
        }
        // Resolve only known shell namespaces, without enumerating any of their contents.
        [DllImport("shell32.dll",CharSet=CharSet.Unicode,ExactSpelling=true)]
        static extern int SHParseDisplayName(string name,IntPtr context,out IntPtr pidl,uint flags,IntPtr attributes);
        [StructLayout(LayoutKind.Sequential,CharSet=CharSet.Unicode)]
        struct ShellRequest {
            public int Size,Mask;
            public IntPtr Owner;
            public string Verb,File,Parameters,Directory;
            public int Show;
            public IntPtr Instance,Item,Class,Key;
            public uint HotKey;
            public IntPtr Icon,Process;
        }
        [DllImport("shell32.dll",CharSet=CharSet.Unicode,ExactSpelling=true)]
        static extern bool ShellExecuteExW(ref ShellRequest request);
        static bool OpenFolder(IntPtr item){
            // SEE_MASK_IDLIST | SEE_MASK_FLAG_NO_UI. Only the open verb is used.
            var request=new ShellRequest {Size=Marshal.SizeOf(typeof(ShellRequest)),Mask=0x404,Verb="open",Item=item,Show=1};
            return ShellExecuteExW(ref request);
        }
        internal static bool ResolveFolder(string target,Func<IntPtr,bool> open){
            IntPtr ptr;
            int hr=SHParseDisplayName(target,IntPtr.Zero,out ptr,0,IntPtr.Zero);
            try {return hr>=0 && ptr!=IntPtr.Zero && open(ptr);}
            finally {if(ptr!=IntPtr.Zero)Marshal.FreeCoTaskMem(ptr);}
        }
        static bool HandOff(string target) {
            if(target.StartsWith("shell:",StringComparison.Ordinal))return ResolveFolder(target,OpenFolder);
            using(var p=Process.Start(new ProcessStartInfo(target){UseShellExecute=true,ErrorDialog=false})){}
            return true;
        }
        internal Func<string,bool> send=HandOff;
        void Native(string item) {
            string target=Destination(item);
            if(target==null){Notice("Unavailable. Choose a listed Windows destination.");return;}
            if(item=="Wi-Fi"&&readings.Wifi=="No adapter"){Notice("No Wi-Fi adapter reported. Try Network instead.");return;}
            Menu(false);
            try { if(send(target)){Notice("Sent to Windows  \u00b7  "+item);return;} } catch(Exception){}
            Notice(item+" unavailable. "+(target.StartsWith("shell:")?"Check File Explorer or try This PC.":"Try Windows Settings from Start."));
        }
        Button NativeButton(string name) {
            string glyph=name=="Recycle Bin"?"\uE74D":name=="This PC"?"\uE7F4":name=="Downloads"?"\uE896":
                name=="Pictures"?"\uEB9F":name=="Documents"?"\uE8A5":name=="Network"?"\uE774":
                name=="Wi-Fi"?"\uE701":name=="Sound"?"\uE767":name=="Display"?"\uE7F4":
                name=="Volume mixer"?"\uE9E9":name=="Graphics"?"\uE7F4":name=="Game Mode"?"\uE7FC":
                name=="Power"?"\uE7E8":name=="Date and time"?"\uE787":"\uE713";
            var row=Row();row.Children.Add(Glyph(glyph,15));row.Children.Add(Text("  "+name,13,true));
            var b=Btn("Windows "+name,row,()=>Native(name));
            b.ToolTip=Hint("Open "+name+" in Windows");
            if(name=="Wi-Fi"){wifiLink=b;ToolTipService.SetShowOnDisabled(b,true);UpdateWifiLink();}
            return b;
        }
        void UpdateWifiLink(){
            if(wifiLink==null)return;
            bool enabled=readings.Wifi!="No adapter";
            wifiLink.IsEnabled=enabled;wifiLink.Opacity=enabled?1:.55;
            wifiLink.ToolTip=Hint(enabled?"Open Wi-Fi in Windows":"No Wi-Fi adapter reported. Use Network.");
        }
        void WindowsLinks(Panel body,bool folders) {
            Section(body,folders?"Open in File Explorer":"Open in Windows Settings");
            var links=new WrapPanel();
            foreach(string name in folders?locations:settings)links.Children.Add(NativeButton(name));
            body.Children.Add(links);
        }
        void ReadStatus() {
            if(sampling||closed)return;
            sampling=true;
            var ui=Dispatcher;
            Task.Run(()=>Readings.Capture()).ContinueWith(t=>{
                if(ui.HasShutdownStarted)return;
                ui.BeginInvoke(new Action(()=>{
                    sampling=false;
                    if(closed)return;
                    readings=t.Status==TaskStatus.RanToCompletion?t.Result:new Readings();
                    UpdateReadings();
                }));
            });
        }
        string LinkText(){
            if(readings.Wifi=="Connected")return "Wi-Fi  \u00b7  "+readings.Network;
            return readings.Network;
        }
        void UpdateReadings(){
            RoomReadings();
            UpdateWifiLink();
            if(tray!=null && !quiet) {
                netGlyph.Text=readings.Wifi=="Connected"?"\uE701":"\uE774";
                netLabel.Text=LinkText();batteryLabel.Text=readings.Power;
                int percent;
                charge.Width=int.TryParse(readings.Power.TrimEnd('%'),out percent)?12*percent/100.0:0;
                string tip="Network: "+readings.Network+"  /  Wi-Fi: "+readings.Wifi+"  /  Battery: "+readings.Power+"  /  "+readings.Supply;
                tray.ToolTip=Hint(tip);
                System.Windows.Automation.AutomationProperties.SetName(tray,tip+". Open Settings");
            }
            if(checkedAt!=null) {
                netTitle.Text=readings.Network;
                netSub.Text="Wi-Fi  \u00b7  "+readings.Wifi;
                powerTitle.Text=readings.Power;
                powerSub.Text=readings.Supply;
                checkedAt.Text=readings.At==default(DateTime)?"No reading yet":(quiet?"Snapshot  ":"Checked ")+readings.At.ToString(quiet?"g":"t");
            }
        }
        void Tray(Panel right) {
            var mode=Btn("Quiet mode",quiet?"\u25B6  Resume":"\u263E  Quiet",ToggleQuiet,quiet);
            mode.ToolTip=Hint((quiet?"Resume Stellar":"Pause motion and automatic readings")+"  \u00b7  Ctrl+Shift+Q");
            right.Children.Add(mode);
            var face=Row();
            netLabel=Text("",12,true);batteryLabel=Text("",12,true);
            netGlyph=Glyph("\uE774",15);
            face.Children.Add(netGlyph);face.Children.Add(netLabel);
            charge=new Border{HorizontalAlignment=HorizontalAlignment.Left,Background=B(Accent),Height=6,CornerRadius=new CornerRadius(1)};
            face.Children.Add(new Border{Width=16,Height=10,Padding=new Thickness(1),BorderBrush=B(ink),
                BorderThickness=new Thickness(1),CornerRadius=new CornerRadius(2),Child=charge});
            face.Children.Add(new Border{Width=2,Height=4,Background=B(ink),Margin=new Thickness(1,0,0,0)});
            face.Children.Add(batteryLabel);
            netLabel.Margin=new Thickness(5,0,9,0);batteryLabel.Margin=new Thickness(5,0,0,0);
            tray=Btn("System status",quiet?(object)"Settings":face,()=>Toggle(SettingsPanel),IsShown(SettingsPanel));
            tray.Padding=new Thickness(7,3,7,3);right.Children.Add(tray);
            var time=Row();
            if(clock.Parent!=null)((Panel)clock.Parent).Children.Remove(clock);
            clock.FontSize=12;clock.TextAlignment=TextAlignment.Center;
            time.Children.Add(quiet?Text("Calendar",12,true):clock);
            var date=Btn("Calendar",time,()=>Toggle(Dates),IsShown(Dates));
            date.Padding=new Thickness(7,2,7,2);date.ToolTip=Hint("Calendar  \u00b7  Ctrl+K");
            right.Children.Add(date);
            UpdateReadings();
        }
        Border Reading(string icon,string title,out TextBlock headline,out TextBlock sub) {
            var card=Box(Wash,16,12);card.Margin=new Thickness(3);
            card.BorderBrush=B(Night?"#67516D":"#FFF5FA");
            var stack=new StackPanel();var row=Row();
            row.Children.Add(Glyph(icon,16));row.Children.Add(Text("  "+title,13,true));
            stack.Children.Add(row);headline=Text("",20,true);headline.Margin=new Thickness(0,5,0,3);
            sub=Text("",13);sub.TextWrapping=TextWrapping.Wrap;
            stack.Children.Add(headline);stack.Children.Add(sub);card.Child=stack;return card;
        }
        void SystemPage(Panel body) {
            var session=Row();
            session.Children.Add(Btn("Quiet settings",quiet?"Resume Stellar":"Quiet mode",ToggleQuiet,quiet));
            session.Children.Add(Text("   Ctrl+Shift+Q",12,true));
            body.Children.Add(session);
            var info=Text(quiet?"Quiet mode is on. Motion, clock and background readings are paused. Refresh manually or resume from the taskbar.":"Pause Stellar during play. Your theme and Windows settings stay as they are.",13);
            info.TextWrapping=TextWrapping.Wrap;info.Margin=new Thickness(4,4,4,8);body.Children.Add(info);
            var line=Row();
            line.Children.Add(Btn("Read status","Refresh status",ReadStatus));
            checkedAt=Text("",12);checkedAt.Margin=new Thickness(10,0,0,0);
            line.Children.Add(checkedAt);body.Children.Add(line);
            var cards=new UniformGrid {Columns=2};
            cards.Children.Add(Reading("\uE774","Network",out netTitle,out netSub));
            cards.Children.Add(Reading("\uE7E8","Battery",out powerTitle,out powerSub));
            body.Children.Add(cards);UpdateReadings();
            ScaleControls(body);
            WindowsLinks(body,false);
            Section(body,"Stellar");
            var choices=new WrapPanel();
            choices.Children.Add(Btn("Appearance settings","Personalize",()=>Open(Options)));
            choices.Children.Add(Btn("Toggle photos",picturesHidden?"Show pictures":"Hide pictures",TogglePictures,picturesHidden));
            choices.Children.Add(Btn("Keyboard shortcuts","Keyboard shortcuts",ShowRoomHelp));
            choices.Children.Add(Btn("Reduce motion",prefs.ReduceMotion?"\u2713  Reduce motion":"Reduce motion",ToggleMotion,prefs.ReduceMotion));
            choices.Children.Add(Btn("Save desktop","Save layout",()=>Persist(false)));
            body.Children.Add(choices);
            var tip=Text(SystemParameters.ClientAreaAnimation?"Ctrl+E  Explorer     Ctrl+K  Calendar     Ctrl+I  Settings\nCtrl+T  Task Manager     Ctrl+F  Find apps":"Windows animations are off. Stellar motion is paused.",12);
            tip.TextWrapping=TextWrapping.Wrap;tip.Margin=new Thickness(4,6,0,0);body.Children.Add(tip);
            var motion=Text(!CanAnimate?"Petals and window fades are paused.":prefs.Still?"Petals are off.":prefs.Continuous?
                "Petals pause when you leave Stellar.":"Petals rest after 12 seconds of inactivity.",12);
            motion.TextWrapping=TextWrapping.Wrap;motion.Margin=new Thickness(4,6,0,0);body.Children.Add(motion);
        }

        DateTime calendarDay=DateTime.Today;
        void CheckDay(){
            var today=DateTime.Today;
            if(today==calendarDay)return;
            if(selected==calendarDay && month.Month==selected.Month && month.Year==selected.Year) {
                selected=today;month=new DateTime(today.Year,today.Month,1);
            }
            calendarDay=today;
            if(IsShown(Dates))Fill(Dates);
        }
        void ChangeMonth(int n) {
            if((n<0&&month.Year==1&&month.Month==1)||(n>0&&month.Year==9999&&month.Month==12))return;
            month=month.AddMonths(n);Fill(Dates);
        }
        void MonthPage(Panel body) {
            var heading=new DockPanel();
            var controls=Row();
            controls.Children.Add(Btn("Previous month",Glyph("\uE76B",14),()=>ChangeMonth(-1)));
            controls.Children.Add(Btn("Today","Today",()=>{selected=DateTime.Today;month=new DateTime(selected.Year,selected.Month,1);Fill(Dates);}));
            controls.Children.Add(Btn("Next month",Glyph("\uE76C",14),()=>ChangeMonth(1)));
            DockPanel.SetDock(controls,Dock.Right);heading.Children.Add(controls);
            heading.Children.Add(Text(month.ToString("MMMM yyyy"),19,true));body.Children.Add(heading);
            var grid=new UniformGrid {Columns=7};
            var format=CultureInfo.CurrentCulture.DateTimeFormat;
            int first=(int)format.FirstDayOfWeek;
            for(int i=0;i<7;i++){
                var day=Text(format.AbbreviatedDayNames[(first+i)%7],12,true);
                day.HorizontalAlignment=HorizontalAlignment.Center;day.Margin=new Thickness(0,5,0,6);grid.Children.Add(day);
            }
            for(int i=0;i<((int)month.DayOfWeek-first+7)%7;i++)grid.Children.Add(new Border());
            for(int i=1;i<=DateTime.DaysInMonth(month.Year,month.Month);i++){
                DateTime date=month.AddDays(i-1);
                var button=Btn("Day "+i,i.ToString(),()=>{selected=date;Fill(Dates);},selected==date);
                button.Padding=new Thickness(2);button.ToolTip=Hint(date.ToLongDateString());
                if(date==DateTime.Today){button.Background=B(Accent);button.Foreground=B(Night?"#251A30":"#FFFFFF");}
                grid.Children.Add(button);
            }
            body.Children.Add(grid);
            var bottom=new DockPanel();
            var more=NativeButton("Date and time");DockPanel.SetDock(more,Dock.Right);bottom.Children.Add(more);
            bottom.Children.Add(Text(selected.ToLongDateString(),13,true));body.Children.Add(bottom);
        }
        bool CanAnimate {get{return !quiet && !prefs.ReduceMotion && SystemParameters.ClientAreaAnimation;}}
        void EnterPanel(Border f) {
            f.BeginAnimation(OpacityProperty,null);
            if(CanAnimate && IsActive && WindowState!=WindowState.Minimized)
                f.BeginAnimation(OpacityProperty,new DoubleAnimation(.70,1,TimeSpan.FromMilliseconds(135)){FillBehavior=FillBehavior.Stop});
        }
        void ToggleMotion(){
            prefs.ReduceMotion=!prefs.ReduceMotion;
            foreach(var f in frames.Values)f.BeginAnimation(OpacityProperty,null);
            start.BeginAnimation(OpacityProperty,null);
            Motion();
            if(frames.ContainsKey(SettingsPanel))Fill(SettingsPanel);
            if(frames.ContainsKey(Options))Fill(Options);
            Notice(quiet?"Motion stays paused until you resume Stellar.":prefs.ReduceMotion?"Motion paused. Save layout to remember.":"Following Windows and petal settings.");
        }
        bool Shortcut(Key key,ModifierKeys modifiers) {
            if(quiet)toast.Visibility=Visibility.Collapsed;
            if(WindowShortcut(key,modifiers))return true;
            if(modifiers==ModifierKeys.None && key==System.Windows.Input.Key.F1){ShowRoomHelp();return true;}
            if(modifiers==(ModifierKeys.Control|ModifierKeys.Shift)&&key==System.Windows.Input.Key.H){TogglePictures();return true;}
            if(modifiers==(ModifierKeys.Control|ModifierKeys.Shift)&&key==System.Windows.Input.Key.T){ShowThermals();return true;}
            if(modifiers==(ModifierKeys.Control|ModifierKeys.Shift)&&key==System.Windows.Input.Key.G){ShowGear();return true;}
            if(modifiers==(ModifierKeys.Control|ModifierKeys.Shift)&&key==System.Windows.Input.Key.Q){ToggleQuiet();return true;}
            if(modifiers==ModifierKeys.Control) {
                if(key==System.Windows.Input.Key.G){roomPage=0;Open(GameRoom);return true;}
                if(key==System.Windows.Input.Key.F){Menu(true);UpdateLayout();appSearch.Focus();appSearch.SelectAll();return true;}
                if(key==System.Windows.Input.Key.T){Open(Tasks);return true;}
                if(key==System.Windows.Input.Key.D0||key==System.Windows.Input.Key.NumPad0){ChangeScale(100);return true;}
                if(key==System.Windows.Input.Key.OemPlus||key==System.Windows.Input.Key.Add){StepScale(1);return true;}
                if(key==System.Windows.Input.Key.OemMinus||key==System.Windows.Input.Key.Subtract){StepScale(-1);return true;}
                if(key==System.Windows.Input.Key.Space){
                    Menu(!start.IsVisible);
                    if(start.IsVisible){UpdateLayout();start.MoveFocus(new TraversalRequest(FocusNavigationDirection.First));}
                    return true;
                }
                string name=key==System.Windows.Input.Key.I?SettingsPanel:key==System.Windows.Input.Key.K?Dates:key==System.Windows.Input.Key.E?Files:null;
                if(name==null)return false;
                Open(name);UpdateLayout();
                frames[name].MoveFocus(new TraversalRequest(FocusNavigationDirection.First));return true;
            }
            if(modifiers==(ModifierKeys.Control|ModifierKeys.Shift)&&key==System.Windows.Input.Key.M){ToggleMotion();return true;}
            if(modifiers==ModifierKeys.None&&key==System.Windows.Input.Key.Escape) {
                if(start.Visibility==Visibility.Visible){Menu(false);return true;}
                var top=frames.Where(p=>IsShown(p.Key)).OrderByDescending(p=>Panel.GetZIndex(p.Value)).FirstOrDefault();
                if(top.Key==SettingsPanel||top.Key==Dates||top.Key==GameRoom||top.Key=="App"){ClosePanel(top.Key);return true;}
            }
            return false;
        }
    }
}
