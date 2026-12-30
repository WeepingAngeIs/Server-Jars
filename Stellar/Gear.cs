using System;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;

namespace Stellar {
    public sealed partial class Workspace {
        // Only the two defaults for each role. No stream, endpoint list or device IDs.
        internal sealed class GearValues {
            internal readonly string[] Values=Enumerable.Repeat("Unavailable",7).ToArray();
            internal readonly string[] Names=new string[4];

            [ComImport,Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"),InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
            interface Defaults {
                [PreserveSig] int SkipEnum();
                [PreserveSig] int GetDefaultAudioEndpoint(int flow,int role,out Device item);
            }
            [ComImport,Guid("D666063F-1587-4E43-81F1-B948E807363F"),InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
            interface Device {
                [PreserveSig] int Activate(ref Guid iid,uint context,IntPtr options,
                    [MarshalAs(UnmanagedType.IUnknown)] out object api);
                [PreserveSig] int OpenPropertyStore(uint access,out Properties props);
            }
            [ComImport,Guid("886D8EEB-8CF2-4446-8D02-CDBA1DBDCF99"),InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
            interface Properties {
                [PreserveSig] int SkipCount();
                [PreserveSig] int SkipAt();
                [PreserveSig] int GetValue(ref KeyName key,out Variant result);
            }
            [StructLayout(LayoutKind.Sequential,Pack=4)]
            struct KeyName { internal Guid Group; internal uint Id; }
            [StructLayout(LayoutKind.Explicit,Size=24)]
            struct Variant {
                [FieldOffset(0)] internal ushort Type;
                [FieldOffset(8)] internal IntPtr Value;
            }
            [DllImport("ole32.dll")] static extern int PropVariantClear(ref Variant value);

            // Preserve the endpoint-volume ABI. Only the two getters are called.
            [ComImport,Guid("5CDF2C82-841E-4546-9722-0CF74078229A"),InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
            interface Levels {
                [PreserveSig] int Slot0();
                [PreserveSig] int Slot1();
                [PreserveSig] int Slot2();
                [PreserveSig] int Slot3();
                [PreserveSig] int Slot4();
                [PreserveSig] int Slot5();
                [PreserveSig] int GetMasterVolumeLevelScalar(out float value);
                [PreserveSig] int Slot7();
                [PreserveSig] int Slot8();
                [PreserveSig] int Slot9();
                [PreserveSig] int Slot10();
                [PreserveSig] int Slot11();
                [PreserveSig] int GetMute([MarshalAs(UnmanagedType.Bool)] out bool value);
            }
            static string Label(Device device){
                Properties store=null;
                var key=new KeyName {Group=new Guid("A45C254E-DF1C-4EFD-8020-67D146A850E0"),Id=14};
                Variant raw=new Variant();
                try {
                    if(device.OpenPropertyStore(0,out store)<0 || store==null ||
                       store.GetValue(ref key,out raw)<0 || raw.Type!=31 || raw.Value==IntPtr.Zero)return null;
                    string name=Marshal.PtrToStringUni(raw.Value);
                    return String.IsNullOrWhiteSpace(name)?null:
                        new string(name.Where(c=>!Char.IsControl(c)).Take(96).ToArray()).Trim();
                } finally {
                    PropVariantClear(ref raw);
                    if(store!=null)Marshal.ReleaseComObject(store);
                }
            }
            internal static string Level(float volume,bool? muted){
                string amount=volume>=0 && volume<=1 ?
                    (volume>0 && volume<.005f?"<1%":(volume*100).ToString("0")+"%"):null;
                if(muted==true)return amount==null?"Muted":"Muted \u00b7 "+amount;
                if(amount==null)return "Unavailable";
                return muted.HasValue?amount:amount+" \u00b7 Mute unknown";
            }
            void Sound(Defaults defaults,int index,bool reveal){
                Device device=null;
                object api=null;
                try {
                    int result=defaults.GetDefaultAudioEndpoint(index%2,index<2?1:2,out device);
                    if(result==unchecked((int)0x80070490)){Values[index]="No default";return;}
                    if(result<0 || device==null)return;
                    if(reveal){
                        try{Names[index]=Label(device)??"Name unavailable";}
                        catch(Exception){Names[index]="Name unavailable";}
                    }
                    var iid=typeof(Levels).GUID;
                    if(device.Activate(ref iid,23,IntPtr.Zero,out api)<0 || api==null)return;
                    var levels=(Levels)api;
                    float volume;bool mute;
                    if(levels.GetMasterVolumeLevelScalar(out volume)<0)volume=float.NaN;
                    bool? state=levels.GetMute(out mute)<0?(bool?)null:mute;
                    Values[index]=Level(volume,state);
                } finally {
                    if(api!=null)Marshal.ReleaseComObject(api);
                    if(device!=null)Marshal.ReleaseComObject(device);
                }
            }
            [StructLayout(LayoutKind.Explicit,Size=220)]
            struct Mode {
                [FieldOffset(68)] internal ushort Size;
                [FieldOffset(72)] internal uint Fields;
                [FieldOffset(172)] internal uint Width;
                [FieldOffset(176)] internal uint Height;
                [FieldOffset(184)] internal uint Hz;
            }
            [DllImport("user32.dll",ExactSpelling=true)]
            static extern bool EnumDisplaySettingsW(IntPtr device,int mode,ref Mode result);
            internal static string Display(uint w,uint h,uint rate){
                if(w==0 || h==0)return "Unavailable";
                return w+" \u00d7 "+h+"   \u00b7   "+(rate>1?rate+" Hz":"Rate unknown");
            }
            internal static string Capacity(ulong free,ulong total){
                if(total==0 || free>total)return "Unavailable";
                return (free/1073741824d).ToString("0.0")+" of "+(total/1073741824d).ToString("0.0")+" GiB";
            }
            internal static GearValues Capture(bool names){
                var result=new GearValues();
                var mode=new Mode{Size=(ushort)Marshal.SizeOf(typeof(Mode))};
                try{
                    if(EnumDisplaySettingsW(IntPtr.Zero,-1,ref mode))
                        result.Values[6]=Display(mode.Width,mode.Height,mode.Hz);
                }catch(Exception){}
                try{
                    var ram=new MemoryInfo{Length=(uint)Marshal.SizeOf(typeof(MemoryInfo))};
                    if(GlobalMemoryStatusEx(ref ram))result.Values[4]=Capacity(ram.Available,ram.Total);
                }catch(Exception){}
                try{
                    var drive=new DriveInfo(Path.GetPathRoot(Environment.SystemDirectory));
                    if(drive.DriveType==DriveType.Fixed && drive.IsReady)
                        result.Values[5]=Capacity((ulong)drive.AvailableFreeSpace,(ulong)drive.TotalSize);
                }catch(Exception){}
                Defaults defaults=null;
                try{
                    defaults=(Defaults)Activator.CreateInstance(Type.GetTypeFromCLSID(
                        new Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")));
                    for(int i=0;i<4;i++){
                        try{result.Sound(defaults,i,names);}catch(Exception){}
                    }
                }catch(Exception){}
                finally{if(defaults!=null)Marshal.ReleaseComObject(defaults);}
                return result;
            }
        }

        Func<bool,GearValues> readGear=GearValues.Capture;
        GearView gear;
        int gearInFlight;
        bool requestedGear;
        void ShowGear(){
            if(!Running){Notice("Resume Stellar to check your gear.");return;}
            if(gear!=null && IsShown(GameRoom)){
                Menu(false);Panel.SetZIndex(frames[GameRoom],++front);
                gear.Refresh();return;
            }
            roomPage=3;
            requestedGear=true;
            try{Open(GameRoom);}finally{requestedGear=false;}
        }
        void EndGear(){
            if(gear==null)return;
            gear.Forget();
            gear=null;
        }
        sealed class GearView {
            readonly Workspace app;
            readonly Button refresh,names;
            readonly TextBlock status;
            readonly TextBlock[] values=new TextBlock[7],labels=new TextBlock[4];
            bool reveal,busy;
            int generation;

            internal GearView(Workspace owner,Panel body,bool requested){
                app=owner;
                var actions=new WrapPanel {Margin=new Thickness(0,2,0,2)};
                refresh=app.Btn("Gear refresh","Refresh",Refresh,true);
                names=app.Btn("Gear names","Show names",ToggleNames);
                actions.Children.Add(refresh);
                actions.Children.Add(names);
                actions.Children.Add(app.NativeButton("Sound"));
                actions.Children.Add(app.NativeButton("Display"));
                var heat=app.Btn("Gear temperatures","Temperatures",app.ShowThermals);
                heat.ToolTip=app.Hint("Open or refresh Task Manager temperatures   Ctrl+Shift+T");
                heat.IsEnabled=!app.quiet;
                if(app.quiet)heat.Opacity=.55;
                actions.Children.Add(heat);
                body.Children.Add(actions);
                status=app.RoomText(app.quiet?"Resume Stellar for a new check.":"Choose Refresh for a new snapshot.",13);
                status.Tag="Gear status";
                body.Children.Add(status);
                var cards=new UniformGrid{Columns=2};
                cards.SizeChanged+=delegate{cards.Columns=cards.ActualWidth<408?1:2;};
                body.Children.Add(cards);
                string[] titles={"Audio output","Microphone","Call output","Call microphone",
                                 "Available memory","Free system space","Primary desktop"};
                string[] icons={"\uE767","\uE720","\uE717","\uE720","\uE950","\uEDA2","\uE7F4"};
                for(int i=0;i<titles.Length;i++){
                    var card=Box(app.Night?"#EF392B47":"#F8FFFFFF",13,5);
                    card.Margin=new Thickness(3);
                    card.BorderBrush=B(app.Night?"#66506F":"#EAD2E4");
                    var row=new DockPanel();
                    var icon=app.Glyph(icons[i],17);
                    icon.Foreground=B(app.Night?"#FFBEDD":"#AD346E");
                    icon.Margin=new Thickness(7,2,7,2);
                    icon.VerticalAlignment=VerticalAlignment.Center;
                    row.Children.Add(icon);
                    var stack=new StackPanel();
                    var caption=app.RoomText(titles[i],12,true);
                    caption.Margin=new Thickness(4,1,4,0);
                    stack.Children.Add(caption);
                    var value=app.RoomText("\u2014",15,true);
                    value.Tag="Gear value "+i;
                    value.Margin=new Thickness(4,0,4,1);
                    values[i]=value;
                    stack.Children.Add(value);
                    if(i<4){
                        var detail=app.RoomText("",12);
                        detail.Tag="Gear name "+i;
                        detail.Visibility=Visibility.Collapsed;
                        labels[i]=detail;
                        stack.Children.Add(detail);
                    }
                    row.Children.Add(stack);
                    card.Child=row;
                    if(i<6)cards.Children.Add(card);else body.Children.Add(card);
                }
                body.Children.Add(app.RoomText("System volume and mute settings only. No audio is recorded. Desktop Hz is separate from headset refresh and game FPS.",12));
                SetBusy(false);
                body.IsVisibleChanged+=delegate{
                    if(!body.IsVisible && app.gear==this)app.EndGear();
                };
                if(requested && !app.quiet)body.Loaded+=delegate {
                    if(app.gear==this && body.IsVisible)Refresh();
                };
            }
            void SetBusy(bool value){
                busy=value;
                refresh.IsEnabled=names.IsEnabled=!busy && !app.quiet;
                refresh.Opacity=names.Opacity=refresh.IsEnabled?1:.55;
            }
            void Hide(){
                reveal=false;names.Content="Show names";
                foreach(var label in labels){label.Text="";label.Visibility=Visibility.Collapsed;}
            }
            internal void Forget(){
                generation++;
                Hide();
                foreach(var item in values)item.Text="\u2014";
                status.Text="Snapshot cleared. Refresh to check again.";
                SetBusy(false);
            }
            void ToggleNames(){
                if(reveal){Hide();return;}
                if(!app.Running || busy)return;
                reveal=true;names.Content="Hide names";Refresh();
            }
            internal void Refresh(){
                if(busy || !app.Running || app.gear!=this)return;
                if(System.Threading.Interlocked.CompareExchange(ref app.gearInFlight,1,0)!=0){
                    status.Text="The last check is still finishing. Try again shortly.";Hide();return;
                }
                int token=++generation;
                SetBusy(true);
                status.Text="Checking Windows defaults\u2026";
                foreach(var value in values)value.Text="\u2014";
                foreach(var label in labels){label.Text="";label.Visibility=Visibility.Collapsed;}
                bool includeNames=reveal;
                var capture=app.readGear;
                var ui=app.Dispatcher;
                var read=Task.Run(()=>{
                    try{return capture(includeNames);}catch(Exception){return null;}
                    finally{System.Threading.Interlocked.Exchange(ref app.gearInFlight,0);}
                });
                Task.WhenAny(read,Task.Delay(6000)).ContinueWith(done=>{
                    if(ui.HasShutdownStarted)return;
                    ui.BeginInvoke(new Action(()=>{
                        if(app.gear!=this || generation!=token || !app.Running || !app.IsShown(GameRoom))return;
                        SetBusy(false);
                        var snapshot=done.Result==read?read.Result:null;
                        if(snapshot==null){Hide();status.Text="Check unavailable. Refresh or open Sound and Display.";return;}
                        status.Text="Checked "+DateTime.Now.ToString("T")+"   \u00b7   Refresh after changing devices";
                        for(int i=0;i<values.Length;i++){
                            string value=snapshot.Values[i]??"Unavailable";
                            values[i].Text=value;
                            bool muted=value.StartsWith("Muted") || value=="0%" || value=="No default";
                            values[i].Foreground=B(muted?(app.Night?"#FFD28B":"#8B490D"):(app.Night?"#94E6DF":"#086361"));
                            if(i<4 && reveal && !String.IsNullOrEmpty(snapshot.Names[i])){
                                labels[i].Text=snapshot.Names[i];
                                labels[i].Visibility=Visibility.Visible;
                            }
                        }
                    }));
                });
            }
        }
    }
}
