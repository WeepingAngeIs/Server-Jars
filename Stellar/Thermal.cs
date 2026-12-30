using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.IO.Pipes;
using System.Linq;
using System.Runtime.InteropServices;
using System.Security.AccessControl;
using System.Security.Principal;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;

namespace Stellar {
    public sealed partial class Workspace {
        ThermalPanel temperatures;
        void EndThermals(){
            if(temperatures==null)return;
            temperatures.Stop();
            temperatures=null;
            sample=null;
        }

        // Use only the driver library in the Windows system directory.
        static class GraphicsSensors {
            [StructLayout(LayoutKind.Sequential)]
            struct Memory { public ulong Total,Free,Used; }
            [StructLayout(LayoutKind.Sequential)]
            struct Usage { public uint Gpu,Memory; }
            [DefaultDllImportSearchPaths(DllImportSearchPath.System32)]
            [DllImport("nvml.dll",CallingConvention=CallingConvention.Cdecl)]
            static extern int nvmlInit_v2();
            [DefaultDllImportSearchPaths(DllImportSearchPath.System32)]
            [DllImport("nvml.dll",CallingConvention=CallingConvention.Cdecl)]
            static extern int nvmlShutdown();
            [DefaultDllImportSearchPaths(DllImportSearchPath.System32)]
            [DllImport("nvml.dll",CallingConvention=CallingConvention.Cdecl)]
            static extern int nvmlDeviceGetHandleByIndex_v2(uint index,out IntPtr device);
            [DefaultDllImportSearchPaths(DllImportSearchPath.System32)]
            [DllImport("nvml.dll",CallingConvention=CallingConvention.Cdecl)]
            static extern int nvmlDeviceGetTemperature(IntPtr device,uint sensor,out uint value);
            [DefaultDllImportSearchPaths(DllImportSearchPath.System32)]
            [DllImport("nvml.dll",CallingConvention=CallingConvention.Cdecl)]
            static extern int nvmlDeviceGetPowerUsage(IntPtr device,out uint value);
            [DefaultDllImportSearchPaths(DllImportSearchPath.System32)]
            [DllImport("nvml.dll",CallingConvention=CallingConvention.Cdecl)]
            static extern int nvmlDeviceGetMemoryInfo(IntPtr device,out Memory info);
            [DefaultDllImportSearchPaths(DllImportSearchPath.System32)]
            [DllImport("nvml.dll",CallingConvention=CallingConvention.Cdecl)]
            static extern int nvmlDeviceGetUtilizationRates(IntPtr device,out Usage usage);

            internal static void Read(Dictionary<string,double> values){
                if(!File.Exists(Path.Combine(Environment.SystemDirectory,"nvml.dll")))return;
                try{
                    if(nvmlInit_v2()!=0)return;
                    try{
                        IntPtr d; uint v; Memory m; Usage u;
                        if(nvmlDeviceGetHandleByIndex_v2(0,out d)!=0)return;
                        if(nvmlDeviceGetTemperature(d,0,out v)==0 && v>0 && v<=150)values["GPU"]=v;
                        if(nvmlDeviceGetPowerUsage(d,out v)==0 && v<2000000)values["GPU power"]=v/1000d;
                        if(nvmlDeviceGetMemoryInfo(d,out m)==0 && m.Total>0 && m.Used<=m.Total)values["VRAM used"]=m.Used/1073741824d;
                        if(nvmlDeviceGetUtilizationRates(d,out u)==0 && u.Gpu<=100)values["GPU load"]=u.Gpu;
                    } finally {nvmlShutdown();}
                }catch(DllNotFoundException){}catch(EntryPointNotFoundException){}catch(BadImageFormatException){}
            }
        }

        // Only a deliberate click requests this short, read-only session. The child
        // accepts one request byte, never a command, path, sensor ID or script.
        sealed class AlienwareReader : IDisposable {
            const string Script=@"
$ErrorActionPreference='Stop'
$env:PSModulePath=$env:SystemRoot+'\System32\WindowsPowerShell\v1.0\Modules'
$p=[IO.Pipes.NamedPipeClientStream]::new('.','PIPE_NAME',[IO.Pipes.PipeDirection]::InOut,[IO.Pipes.PipeOptions]::Asynchronous,[Security.Principal.TokenImpersonationLevel]::Anonymous)
try{
 $p.Connect(3000)
 $clock=[Diagnostics.Stopwatch]::StartNew()
 $d=Get-CimInstance -Namespace root\wmi -ClassName AWCCWmiMethodFunction -OperationTimeoutSec 3 | Select-Object -First 1
 function Read-StellarSensor([int]$op,[int]$index){
  if($op -notin 2,3,4,5 -or $index -lt 0 -or $index -gt 255){throw 'Invalid read'}
  $r=Invoke-CimMethod -InputObject $d -MethodName Thermal_Information -Arguments @{arg2=[uint32]($op+256*$index)} -OperationTimeoutSec 3
  if($null -eq $r.argr){throw 'Missing'}
  return [long]$r.argr
 }
 $desc=Read-StellarSensor 2 0
 $nf=$desc -band 255
 $nt=($desc -shr 8) -band 255
 if($nf -gt 8 -or $nt -gt 16){throw 'Unsupported sensors'}
 $ids=[int[]]::new(10)
 for($i=0;$i -lt ($nf+$nt);$i++){
  $raw=Read-StellarSensor 3 $i
  if($i -lt $nf -and $raw -gt 0 -and $raw -lt 256){$ids[$i+2]=$raw}
  if($i -ge $nf -and $raw -eq 257){$ids[0]=1}
  if($i -ge $nf -and $raw -eq 262){$ids[1]=6}
 }
 $request=[byte[]]::new(1)
 $packet=[byte[]]::new(20)
 for($n=0;$n -lt 120 -and $clock.Elapsed.TotalMinutes -lt 10;$n++){
  $t=$p.ReadAsync($request,0,1)
  if(!$t.Wait(30000) -or $t.Result -ne 1 -or $request[0] -ne 1){break}
  if($clock.Elapsed.TotalMinutes -ge 10){break}
  $v=[uint16[]]::new(10)
  for($j=0;$j -lt 10;$j++){
   $v[$j]=65535
   if(!$ids[$j]){continue}
   if($j -lt 2){$x=Read-StellarSensor 4 $ids[$j]}else{$x=Read-StellarSensor 5 $ids[$j]}
   if($x -ge 0 -and $x -le 50000){$v[$j]=$x}
  }
  [Buffer]::BlockCopy($v,0,$packet,0,20)
  $p.Write($packet,0,20)
 }
} finally {$p.Dispose()}
";
            readonly string name="stellar-"+Guid.NewGuid().ToString("N");
            readonly NamedPipeServerStream pipe;
            volatile bool closed;
            Process child;
            internal volatile bool Ended;
            internal Action OnExit;
            internal AlienwareReader(){
                var acl=new PipeSecurity();
                acl.AddAccessRule(new PipeAccessRule(new SecurityIdentifier(WellKnownSidType.NetworkSid,null),
                    PipeAccessRights.FullControl,AccessControlType.Deny));
                using(var identity=WindowsIdentity.GetCurrent())
                    acl.AddAccessRule(new PipeAccessRule(identity.User,PipeAccessRights.FullControl,AccessControlType.Allow));
                acl.AddAccessRule(new PipeAccessRule(new SecurityIdentifier(WellKnownSidType.BuiltinAdministratorsSid,null),
                    PipeAccessRights.ReadWrite,AccessControlType.Allow));
                pipe=new NamedPipeServerStream(name,PipeDirection.InOut,1,PipeTransmissionMode.Byte,PipeOptions.Asynchronous,64,64,acl);
            }
            internal ProcessStartInfo Request(){
                return new ProcessStartInfo{
                    FileName=Path.Combine(Environment.SystemDirectory,@"WindowsPowerShell\v1.0\powershell.exe"),
                    WorkingDirectory=Environment.SystemDirectory,UseShellExecute=true,Verb="runas",
                    Arguments="-NoLogo -NoProfile -NonInteractive -WindowStyle Hidden -Command \""+Script.Replace("PIPE_NAME",name)+"\""
                };
            }
            internal void Connect(){
                if(closed)throw new ObjectDisposedException("Reader");
                var wait=pipe.BeginWaitForConnection(null,null);
                Watch(Process.Start(Request()));
                if(!wait.AsyncWaitHandle.WaitOne(10000))throw new IOException();
                pipe.EndWaitForConnection(wait);
            }
            // Windows signals process exit. No polling or automatic reconnection.
            internal void Watch(Process process){
                if(process==null)throw new IOException();
                lock(pipe){
                    if(closed){process.Dispose();throw new ObjectDisposedException("Reader");}
                    child=process;
                    child.Exited+=delegate{
                        Ended=true;
                        var notify=OnExit;
                        if(!closed && notify!=null)notify();
                    };
                    child.EnableRaisingEvents=true;
                }
            }
            internal void Read(Dictionary<string,double> values){
                pipe.WriteByte(1);
                byte[] packet=new byte[20];
                int count=0;
                var watch=Stopwatch.StartNew();
                while(count<packet.Length){
                    var chunk=pipe.ReadAsync(packet,count,packet.Length-count);
                    if(!chunk.Wait(Math.Max(0,9000-(int)watch.ElapsedMilliseconds)) || chunk.Result==0)throw new IOException();
                    count+=chunk.Result;
                }
                Decode(packet,values);
            }
            internal static void Decode(byte[] packet,Dictionary<string,double> values){
                if(packet==null || packet.Length!=20)throw new InvalidDataException();
                for(int j=0;j<10;j++){
                    int n=BitConverter.ToUInt16(packet,j*2);
                    if(j==0 && n>0 && n<=150)values["CPU"]=n;
                    if(j==1 && n>0 && n<=150 && !values.ContainsKey("GPU"))values["GPU"]=n;
                    if(j>=2 && n<=50000)values["Fan "+(j-1)]=n;
                }
            }
            public void Dispose(){
                lock(pipe){
                    if(closed)return;
                    closed=true;OnExit=null;
                    if(child!=null){child.Dispose();child=null;}
                    pipe.Dispose();
                }
            }
        }

        Action<Dictionary<string,double>> readGraphics=GraphicsSensors.Read;
        sealed class ThermalPanel {
            internal readonly StackPanel Page;
            readonly Workspace app;
            readonly TextBlock status;
            readonly Button refresh,units,live,connect,pin;
            readonly StackPanel rows=new StackPanel();
            readonly string vendor=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles),
                @"Alienware\Alienware Command Center\AWCC\AWCC.exe");
            Dictionary<string,double> current=new Dictionary<string,double>();
            readonly Dictionary<string,double> peak=new Dictionary<string,double>();
            readonly Dictionary<string,string> peakTimes=new Dictionary<string,string>();
            readonly Dictionary<string,double> baseline=new Dictionary<string,double>();
            string sampled="",pinned="",message="";
            bool vendorGpu,compact;
            AlienwareReader reader;
            bool fahrenheit,busy,automatic,stopped;
            int ticks;

            internal ThermalPanel(Workspace owner,StackPanel page){
                Page=page;app=owner;
                var actions=new WrapPanel();
                refresh=app.Btn("Read temperatures","Refresh",()=>Read(false),true);
                live=app.Btn("Live temperatures","Live: off",Toggle);
                units=app.Btn("Temperature units","Use \u00b0F",()=>{fahrenheit=!fahrenheit;Draw();});
                actions.Children.Add(refresh);actions.Children.Add(live);actions.Children.Add(units);
                pin=app.Btn("Pin temperatures","Pin sample",Pin);
                pin.ToolTip=app.Hint("Keep this sample. Refresh when you return to compare readings.");
                actions.Children.Add(pin);
                actions.Children.Add(app.Btn("Reset temperature peaks","Reset peaks",()=>{peak.Clear();Draw();}));
                foreach(Button b in actions.Children)b.Padding=new Thickness(8,5,8,5);
                page.Children.Add(actions);
                status=app.TaskText("Reading sensors...",13,true);
                status.Tag="Thermal status";
                status.Margin=new Thickness(6,3,4,6);
                page.Children.Add(status);
                page.Children.Add(rows);
                rows.SizeChanged+=delegate{
                    bool narrow=rows.ActualWidth<435;
                    if(!stopped && compact!=narrow){compact=narrow;Draw();}
                };
                var controls=new WrapPanel();
                bool available=File.Exists(vendor);
                connect=app.Btn("Connect sensors","Connect CPU + fans (admin)",Connect);
                var settings=app.Btn("Throttle target","Throttle target...",OpenControls);
                controls.Children.Add(connect);controls.Children.Add(settings);
                connect.IsEnabled=settings.IsEnabled=available;
                if(!available)connect.Opacity=settings.Opacity=.5;
                page.Children.Add(controls);
                var note=app.TaskText(available?
                    "CPU access is read-only and ends after 30 s idle or 10 min. Live pauses while you play in another window.":
                    "Alienware controls not found. Use your PC maker's thermal utility. Live samples available sensors every 6 s while active.");
                note.Margin=new Thickness(6,3,6,5);page.Children.Add(note);
                var guide=app.TaskText(available?
                    "Alienware Command Center  >  Settings  >  Performance  >  TCC Offset. Brief spikes above the target are possible.":
                    "GPU readings require a supported NVIDIA driver. Peaks reflect only the samples taken here.");
                guide.Margin=new Thickness(6,0,6,4);page.Children.Add(guide);
                Draw();
                if(Page.IsVisible)Read(false);
                else Page.Loaded+=FirstSample;
            }
            void FirstSample(object sender,RoutedEventArgs args){
                Page.Loaded-=FirstSample;
                if(app.temperatures==this && Page.IsVisible)Read(false);
            }

            void OpenControls(){
                if(stopped || !app.Running || !File.Exists(vendor))return;
                try{
                    using(Process.Start(new ProcessStartInfo(vendor){UseShellExecute=false,WorkingDirectory=Path.GetDirectoryName(vendor)})){}
                }catch(Exception){status.Text="Open Alienware Command Center from Start, then Settings and Performance.";}
            }
            void Connect(){
                if(stopped || !app.Running || busy || !File.Exists(vendor))return;
                if(reader!=null){
                    Disconnect();
                    Read(false);
                    return;
                }
                try{reader=new AlienwareReader();}
                catch(Exception){status.Text="Sensor connection unavailable. Use Alienware Command Center.";return;}
                WatchReader(reader);
                Read(true);
            }
            internal void WatchReader(AlienwareReader session){
                var ui=app.Dispatcher;
                session.OnExit=()=>{
                    if(!ui.HasShutdownStarted)ui.BeginInvoke(new Action(()=>{
                        if(!stopped && reader==session && !busy)Expired();
                    }));
                };
            }
            void Expired(){
                Disconnect();
                foreach(var key in current.Keys.Where(k=>k=="CPU" || k.StartsWith("Fan ") ||
                        (k=="GPU" && vendorGpu)).ToArray()){
                    // Preserve only the explicitly pinned CPU reference for a
                    // comparison after the user chooses to reconnect.
                    current.Remove(key);Forget(key,key=="CPU");
                }
                vendorGpu=false;
                message=baseline.ContainsKey("CPU")?"CPU pin kept. Reconnect to compare.":"CPU session ended. Reconnect to read CPU and fans.";
                Draw();
            }
            void Disconnect(){
                if(reader!=null){reader.Dispose();reader=null;}
                connect.Content="Connect CPU + fans (admin)";
            }
            internal void Stop(){
                stopped=true;
                Page.Loaded-=FirstSample;
                Disconnect();current.Clear();peak.Clear();peakTimes.Clear();baseline.Clear();
            }
            void Toggle(){
                if(stopped || !app.Running)return;
                automatic=!automatic;ticks=0;
                live.Content=automatic?"Live: 6 s":"Live: off";
                live.Background=B(automatic?app.Selection:app.Surface);
                Describe();
                app.sample=null;
                if(automatic)app.sample=()=>{
                    if(!stopped && !busy && ++ticks>=3){ticks=0;Read(false);}
                };
            }
            internal void Refresh(){Read(false);}
            void Read(bool request){
                if(stopped || !app.Running || busy)return;
                busy=true;
                refresh.IsEnabled=connect.IsEnabled=pin.IsEnabled=false;
                status.Text=request?"Waiting for Windows approval...":"Reading sensors...";
                var session=reader;
                var read=app.readGraphics;
                var ui=app.Dispatcher;
                Task.Run(()=>{
                    var values=new Dictionary<string,double>();
                    try{read(values);}catch(Exception){values.Clear();}
                    bool gpuFromDriver=values.ContainsKey("GPU");
                    if(session!=null){
                        try{
                            if(request)session.Connect();
                            session.Read(values);
                        }catch(Exception){
                            session.Dispose();
                            return Tuple.Create(values,false,false);
                        }
                    }
                    return Tuple.Create(values,true,!gpuFromDriver && values.ContainsKey("GPU"));
                }).ContinueWith(t=>{
                    if(t.IsFaulted)t.Exception.Handle(e=>true);
                    if(ui.HasShutdownStarted)return;
                    ui.BeginInvoke(new Action(()=>{
                        if(stopped || !app.Running || app.temperatures!=this || !Page.IsVisible)return;
                        bool ok=t.Status==TaskStatus.RanToCompletion && t.Result.Item2;
                        busy=false;
                        if(!ok)Disconnect();
                        refresh.IsEnabled=true;
                        connect.IsEnabled=File.Exists(vendor);
                        connect.Content=reader!=null?"Disconnect sensors":"Connect CPU + fans (admin)";
                        bool fromVendor=ok && t.Result.Item3;
                        if(vendorGpu!=fromVendor)Forget("GPU");
                        vendorGpu=fromVendor;
                        message=!ok?"Sensor session ended or declined. Reconnect to retry.":
                            reader!=null && !t.Result.Item1.ContainsKey("CPU")?"CPU sensor unavailable.":"";
                        Present(t.Status==TaskStatus.RanToCompletion?t.Result.Item1:new Dictionary<string,double>());
                        if(reader!=null && reader.Ended)Expired();
                    }));
                });
            }

            internal void Present(Dictionary<string,double> values){
                current=new Dictionary<string,double>(values);
                sampled=DateTime.Now.ToString("T");
                foreach(string name in peak.Keys.Except(current.Keys).ToArray())Forget(name,name=="CPU" && reader==null);
                Draw();
            }
            void Forget(string name,bool keepPin=false){
                peak.Remove(name);peakTimes.Remove(name);
                if(!keepPin)baseline.Remove(name);
            }
            void Pin(){
                if(stopped || busy)return;
                if(baseline.Count>0){baseline.Clear();pinned="";}
                else{
                    pinned=sampled;
                    foreach(var pair in current)baseline[pair.Key]=pair.Value;
                }
                Draw();
            }
            internal void Describe(){
                if(busy || stopped)return;
                var parts=new List<string>();
                if(current.Count>0)parts.Add("Sample "+sampled);
                else if(message=="")parts.Add("No readings available.");
                if(baseline.Count>0)parts.Add("Pinned "+pinned);
                if(automatic && !app.IsActive)parts.Add("Live paused");
                if(message!="")parts.Add(message);
                else if(baseline.ContainsKey("CPU") && !current.ContainsKey("CPU"))parts.Add("Reconnect to compare CPU");
                else if(current.Count>0 && baseline.Count==0)parts.Add("Pin to compare after playing");
                status.Text=String.Join("   \u00b7   ",parts);
            }
            string Change(string name,double value){
                double before;
                if(!baseline.TryGetValue(name,out before))return "\u2014";
                double diff=value-before;
                if(fahrenheit && (name=="CPU" || name=="GPU"))diff*=1.8;
                diff=Math.Round(diff,1);
                string unit=name=="GPU load"?" pp":name=="GPU power"?" W":name=="VRAM used"?" GiB":
                    name.StartsWith("Fan ")?" RPM":fahrenheit?" \u00b0F":" \u00b0C";
                return (diff>0?"+":"")+diff.ToString("0.#")+unit;
            }
            string Format(string name,double value){
                if(name=="CPU" || name=="GPU")return (fahrenheit?value*1.8+32:value).ToString("0.#")+(fahrenheit?" \u00b0F":" \u00b0C");
                if(name=="GPU load")return value.ToString("0")+"%";
                if(name=="VRAM used")return value.ToString("0.0")+" GiB";
                if(name=="GPU power")return value.ToString("0.0")+" W";
                return value.ToString("0")+" RPM";
            }
            void Line(string title,string now,string high,bool band,string change="\u2014"){
                var g=new Grid();
                bool header=title=="Sensor";
                int columns=baseline.Count>0?4:3;
                for(int i=compact?1:0;i<columns;i++)g.ColumnDefinitions.Add(new ColumnDefinition());
                if(compact){
                    g.RowDefinitions.Add(new RowDefinition{Height=GridLength.Auto});
                    g.RowDefinitions.Add(new RowDefinition{Height=GridLength.Auto});
                }
                var card=Box(header?app.Wash:band?app.Surface:app.Night?"#DB392C47":"#FDECF6",10,0);
                card.BorderThickness=new Thickness(0);
                card.Margin=new Thickness(3,1,3,1);
                string[] names={title,now,high,change};
                for(int i=0;i<columns;i++){
                    if(header && compact && i==0)continue;
                    var item=app.TaskText(names[i],header || (compact && i>0)?13:
                        (title=="CPU" || title=="GPU") && i>0 && now!="Unavailable"?17:14,true);
                    item.Margin=compact?new Thickness(3,3,3,3):new Thickness(6,5,6,5);
                    item.Tag="Thermal "+title+" "+i;
                    if(i>0)item.TextAlignment=TextAlignment.Center;
                    if(!header && i==1 && now!="Unavailable")item.Foreground=B(app.Night?"#8EDDE0":"#116166");
                    if(!header && i==2)item.Foreground=B(app.Night?"#FFBEDD":"#77355A");
                    if(i==2 && peakTimes.ContainsKey(title))item.ToolTip=app.Hint("Peak at "+peakTimes[title]);
                    if(i==3){
                        if(!header)item.Foreground=B(app.Night?"#D9BEFF":"#573987");
                        item.ToolTip=app.Hint(!header && baseline.ContainsKey(title)?
                            "Pinned at "+pinned+"   "+Format(title,baseline[title]):"Change from pinned sample. pp means percentage points.");
                    }
                    if(compact && i==0)Grid.SetColumnSpan(item,columns-1);
                    else{
                        Grid.SetColumn(item,compact?i-1:i);
                        if(compact)Grid.SetRow(item,1);
                    }
                    g.Children.Add(item);
                }
                card.Child=g;rows.Children.Add(card);
            }
            void Draw(){
                Describe();
                pin.Content=baseline.Count>0?"Unpin":"Pin sample";
                pin.IsEnabled=!busy && (current.Count>0 || baseline.Count>0);
                pin.Background=B(baseline.Count>0?app.Selection:app.Surface);
                units.Content=fahrenheit?"Use \u00b0C":"Use \u00b0F";
                rows.Children.Clear();
                Line("Sensor","Sample","Peak",false,"Change");
                bool band=false;
                foreach(string name in new[]{"CPU","GPU","GPU load","GPU power","VRAM used"}.Concat(current.Keys.Where(k=>k.StartsWith("Fan ")).OrderBy(k=>k))){
                    double value;
                    if(!current.TryGetValue(name,out value)){
                        if(name=="CPU" || name=="GPU")Line(name,"Unavailable","\u2014",band=!band);
                        continue;
                    }
                    if(!peak.ContainsKey(name) || value>peak[name]){
                        peak[name]=value;peakTimes[name]=sampled;
                    }
                    Line(name,Format(name,value),Format(name,peak[name]),band=!band,Change(name,value));
                }
            }
        }
    }
}
