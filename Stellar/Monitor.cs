using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Linq;
using System.Runtime.InteropServices;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Media;

namespace Stellar {
    public sealed partial class Workspace {
        // The normal two-second desktop tick reads only aggregate Windows counters
        // and this host. No process list is created until the user requests it.
        [DllImport("kernel32.dll")] static extern bool GetSystemTimes(out long idle,out long kernel,out long user);
        [DllImport("kernel32.dll")] static extern ushort GetActiveProcessorGroupCount();
        [StructLayout(LayoutKind.Sequential)]
        struct MemoryInfo {
            public uint Length,Load;
            public ulong Total,Available,PageTotal,PageFree,VirtualTotal,VirtualFree,Extended;
        }
        [DllImport("kernel32.dll")] static extern bool GlobalMemoryStatusEx(ref MemoryInfo info);
        struct Times {
            public long Idle,Total;
            public static Times Read(){
                long i,k,u;
                // GetSystemTimes only covers one processor group.
                return GetActiveProcessorGroupCount()==1 && GetSystemTimes(out i,out k,out u)
                    ?new Times {Idle=i,Total=k+u}:new Times();
            }
            public double BusySince(Times previous){
                long delta=Total-previous.Total,rest=Idle-previous.Idle;
                // Windows includes idle time in kernel time.
                return previous.Total>0 && delta>0 && rest>=0 && rest<=delta?100.0*(delta-rest)/delta:Double.NaN;
            }
        }
        static void AppendReading(List<double> history,double value){
            history.Add(value);
            if(history.Count>40)history.RemoveAt(0);
        }
        readonly List<double> pcCpu=new List<double>(),pcRam=new List<double>();
        sealed class Trend : FrameworkElement {
            readonly List<double> samples;
            readonly Pen stroke,rule;
            public Trend(List<double> data,Brush accent,Brush guide){
                samples=data;stroke=new Pen(accent,2.2);rule=new Pen(guide,1);
                Height=40;Margin=new Thickness(0,6,0,7);IsHitTestVisible=false;
            }
            protected override void OnRender(DrawingContext context){
                double width=Math.Max(0,ActualWidth-8),height=Math.Max(0,ActualHeight-8);
                for(int i=0;i<=2;i++){
                    double y=4+i*height/2;
                    context.DrawLine(rule,new Point(0,y),new Point(ActualWidth,y));
                }
                Point? previous=null;
                for(int i=0;i<samples.Count;i++){
                    if(Double.IsNaN(samples[i])){previous=null;continue;}
                    var p=new Point(4+width*(40-samples.Count+i)/39,4+height*(1-samples[i]/100));
                    if(previous.HasValue)context.DrawLine(stroke,previous.Value,p);
                    else context.DrawEllipse(stroke.Brush,null,p,2,2);
                    previous=p;
                }
                if(previous.HasValue)context.DrawEllipse(stroke.Brush,null,previous.Value,3,3);
            }
        }
        TextBlock TaskText(string value,double size=13,bool bold=false){
            var label=Text(value,size,bold);
            label.TextWrapping=TextWrapping.Wrap;
            return label;
        }
        class Metric {
            public TextBlock Value,Detail,Host;
            public Trend Graph;
        }
        Metric MetricCard(Panel parent,bool cpu){
            var card=Box(Night?"#F2392B45":"#F9FFFFFF",16,12);
            card.Margin=new Thickness(3);
            card.BorderBrush=B(Night?"#75506C":"#E8CDD9");
            var stack=new StackPanel();
            var title=Row();
            string name=cpu?"CPU":"Memory";
            var color=cpu?Accent:Night?"#8EDDE0":"#167F82";
            title.Children.Add(Landscape.Flower(19,color));
            title.Children.Add(Text("  PC "+name,15,true));
            stack.Children.Add(title);
            var metric=new Metric {
                Value=TaskText("Sampling\u2026",25,true),
                Detail=TaskText(cpu?"All logical processors":"Physical RAM"),
                Graph=new Trend(cpu?pcCpu:pcRam,B(color),B(Night?"#65516D":"#E5D7E3")),
                Host=TaskText("",14,true)
            };
            metric.Value.Tag="PC "+name;
            metric.Host.Tag="Host "+name;
            stack.Children.Add(metric.Value);stack.Children.Add(metric.Detail);stack.Children.Add(metric.Graph);
            stack.Children.Add(metric.Host);
            card.Child=stack;parent.Children.Add(card);
            return metric;
        }
        static string Percent(double value){
            return Double.IsNaN(value)?"Unknown":value.ToString("0.0")+"%";
        }
        void MonitorCards(Panel body){
            var cards=new UniformGrid {Columns=2};
            cards.SizeChanged+=delegate {cards.Columns=cards.ActualWidth<365?1:2;};
            var cpu=MetricCard(cards,true);
            var ram=MetricCard(cards,false);
            body.Children.Add(cards);
            var detail=TaskText("");
            detail.Margin=new Thickness(6,3,6,0);body.Children.Add(detail);
            var description=TaskText("Last 40 readings on a 0\u2013100% scale. Stellar includes its PowerShell host and shows private memory.");
            description.Margin=new Thickness(6,3,6,2);body.Children.Add(description);
            Times last=Times.Read();
            TimeSpan previous;
            using(var p=Process.GetCurrentProcess())previous=p.TotalProcessorTime;
            var period=Stopwatch.StartNew();
            Action<bool> update=initial=>{
                var memory=new MemoryInfo {Length=(uint)Marshal.SizeOf(typeof(MemoryInfo))};
                double used=Double.NaN;
                if(GlobalMemoryStatusEx(ref memory) && memory.Total>0 && memory.Available<=memory.Total){
                    double bytes=memory.Total-memory.Available;
                    used=100*bytes/memory.Total;
                    ram.Detail.Text=(bytes/1073741824d).ToString("0.0")+" / "+(memory.Total/1073741824d).ToString("0.0")+" GiB";
                } else ram.Detail.Text="Physical RAM";
                ram.Value.Text=Percent(used);
                var current=Times.Read();
                double busy=current.BusySince(last);
                using(var p=Process.GetCurrentProcess()){
                    var now=p.TotalProcessorTime;
                    double own=Math.Min(100,Math.Max(0,100*(now-previous).TotalMilliseconds/(Math.Max(1,period.Elapsed.TotalMilliseconds)*Environment.ProcessorCount)));
                    double mib=p.PrivateMemorySize64/1048576d;
                    ram.Host.Text="Stellar   "+mib.ToString("0.0")+" MiB";
                    cpu.Host.Text="Stellar   "+(initial?"\u2026":Percent(own));
                    if(!initial){
                        cpu.Value.Text=Percent(busy);
                        AppendReading(usage,own);AppendReading(allocations,mib);
                        AppendReading(pcCpu,busy);AppendReading(pcRam,used);
                        cpu.Graph.InvalidateVisual();ram.Graph.InvalidateVisual();
                    }
                    previous=now;last=current;period.Restart();
                }
                detail.Text="Updated "+DateTime.Now.ToString("T")+"   \u00b7   Every 2 s while active";
            };
            update(true);
            sample=()=>update(false);
        }

        ProcessView processView;
        void Monitor(Panel body){
            if(processView!=null){processView.Clear();processView=null;}
            var tabs=new WrapPanel();body.Children.Add(tabs);
            var page=new StackPanel();body.Children.Add(page);
            Action<bool> select=null;
            var overview=Btn("Task overview","Overview",()=>select(false));
            var processes=Btn("Top processes","Top processes",()=>select(true));
            tabs.Children.Add(overview);tabs.Children.Add(processes);
            processes.IsEnabled=Running;
            if(!Running)processes.Opacity=.55;
            select=showProcesses=>{
                if(showProcesses && !Running)return;
                if(processView!=null){processView.Clear();processView=null;}
                page.Children.Clear();sample=null;
                var inactive=B(Night?"#C03C304C":"#80FFFFFF");
                overview.Background=showProcesses?inactive:B(Selection);
                processes.Background=showProcesses?B(Selection):inactive;
                if(showProcesses){
                    processView=new ProcessView(this,page);
                    return;
                }
                if(Running && IsShown(Tasks))MonitorCards(page);
                else page.Children.Add(TaskText("Readings are paused. Choose Resume on the taskbar to see PC usage and processes.",14,true));
                MonitorWindows(page);
            };
            body.IsVisibleChanged+=delegate {
                if(!body.IsVisible && processView!=null && processView.Page==page){
                    processView.Clear();processView=null;
                }
            };
            select(false);
        }

        // One button press, one local interval. Exited and restricted processes
        // are tolerated. No command lines, paths, user names or titles are read.
        sealed class Snapshot {
            internal readonly List<string> Names=new List<string>();
            internal readonly List<double> Cpu=new List<double>();
            internal readonly List<long> Bytes=new List<long>();
            internal static Snapshot Read(CancellationToken stop){
                stop.ThrowIfCancellationRequested();
                var result=new Snapshot();
                var items=Process.GetProcesses();
                try {
                    var before=new Dictionary<Process,Tuple<TimeSpan,TimeSpan>>();
                    var watch=Stopwatch.StartNew();
                    foreach(var p in items){
                        stop.ThrowIfCancellationRequested();
                        if(p.Id==0)continue;
                        try {before[p]=Tuple.Create(p.TotalProcessorTime,watch.Elapsed);}catch(InvalidOperationException){}catch(System.ComponentModel.Win32Exception){}
                    }
                    if(stop.WaitHandle.WaitOne(1000))stop.ThrowIfCancellationRequested();
                    foreach(var p in items){
                        stop.ThrowIfCancellationRequested();
                        if(p.Id==0)continue;
                        try {
                            double cpu=-1;
                            Tuple<TimeSpan,TimeSpan> start;
                            if(before.TryGetValue(p,out start)){
                                var delta=p.TotalProcessorTime-start.Item1;
                                var elapsed=watch.Elapsed-start.Item2;
                                if(delta.Ticks>=0 && elapsed.Ticks>0)cpu=Math.Min(100,100*delta.TotalMilliseconds/(elapsed.TotalMilliseconds*Environment.ProcessorCount));
                            }
                            long memory=p.WorkingSet64;
                            result.Names.Add(p.ProcessName);result.Cpu.Add(cpu);result.Bytes.Add(memory);
                        } catch(InvalidOperationException){}catch(System.ComponentModel.Win32Exception){}
                    }
                    return result;
                } finally {foreach(var p in items)p.Dispose();}
            }
        }
        void ShowProcessRows(string[] names,double[] cpu,long[] bytes){
            if(processView!=null && Running && IsShown(Tasks))processView.Display(names,cpu,bytes);
        }

        sealed class ProcessView {
            readonly Workspace app;
            internal readonly StackPanel Page;
            readonly TextBlock status;
            readonly TextBox filter;
            readonly StackPanel rows=new StackPanel();
            readonly Button read,clear;
            readonly Button[] sort;
            string[] names;
            double[] cpu;
            long[] bytes;
            int order=1;
            CancellationTokenSource pending;
            public ProcessView(Workspace owner,StackPanel page){
                app=owner;Page=page;
                var intro=app.TaskText("Read process names, CPU over one second and memory at the start. Results stay here until you clear or leave this view.");
                intro.Margin=new Thickness(6,6,6,4);page.Children.Add(intro);
                var actions=new WrapPanel();
                read=app.Btn("Read processes","Read snapshot",Capture,true);
                clear=app.Btn("Clear processes","Clear",Clear);
                actions.Children.Add(read);actions.Children.Add(clear);page.Children.Add(actions);
                status=app.TaskText("No snapshot yet",14,true);status.Margin=new Thickness(6,6,6,4);page.Children.Add(status);
                var filterRow=new DockPanel {Margin=new Thickness(4,4,4,6)};
                filterRow.Children.Add(app.Text("Filter   ",14,true));
                filter=new TextBox {Tag="Process filter",FontSize=15,Background=B(app.Surface),Foreground=B(app.ink),
                    BorderThickness=new Thickness(0),CaretBrush=B(app.ink),MaxLength=64,IsUndoEnabled=false};
                System.Windows.Automation.AutomationProperties.SetName(filter,"Filter processes by name");
                filter.TextChanged+=delegate {Render();};
                var field=Box(app.Surface,10,6);field.BorderBrush=B(app.Accent);field.Child=filter;
                filterRow.Children.Add(field);page.Children.Add(filterRow);
                var headings=Line();
                sort=new[]{app.Btn("Sort name","Name",()=>Sort(0)),app.Btn("Sort CPU","CPU",()=>Sort(1)),app.Btn("Sort memory","Memory",()=>Sort(2))};
                for(int i=0;i<sort.Length;i++){
                    sort[i].Padding=new Thickness(4,3,4,3);Grid.SetColumn(sort[i],i);headings.Children.Add(sort[i]);
                }
                page.Children.Add(headings);page.Children.Add(rows);
                var note=app.TaskText("Up to 12 matching processes. Memory includes shared pages. A dash means CPU usage was unavailable.");
                note.Margin=new Thickness(6,5,6,4);page.Children.Add(note);
                Sort(1);
            }
            static Grid Line(){
                var grid=new Grid();
                grid.ColumnDefinitions.Add(new ColumnDefinition());
                grid.ColumnDefinitions.Add(new ColumnDefinition {Width=new GridLength(72)});
                grid.ColumnDefinitions.Add(new ColumnDefinition {Width=new GridLength(102)});
                return grid;
            }
            void Sort(int index){
                order=index;
                string[] labels={"Name","CPU","Memory"};
                for(int i=0;i<sort.Length;i++){
                    bool active=i==order;
                    sort[i].Content=labels[i]+(active?(i==0?"  \u2191":"  \u2193"):"");
                    sort[i].Background=B(active?app.Selection:app.Surface);
                }
                Render();
            }
            void Capture(){
                if(pending!=null || !app.Running || !Page.IsVisible)return;
                Clear();
                read.IsEnabled=false;read.Opacity=.55;
                status.Text="Measuring CPU for one second\u2026";
                var request=new CancellationTokenSource();
                pending=request;
                var ui=app.Dispatcher;
                Task.Run(()=>Snapshot.Read(request.Token),request.Token).ContinueWith(t=>{
                    var result=t.Status==TaskStatus.RanToCompletion?t.Result:null;
                    if(t.IsFaulted)t.Exception.Handle(e=>true);
                    if(ui.HasShutdownStarted){request.Dispose();return;}
                    ui.BeginInvoke(new Action(()=>{
                        request.Dispose();
                        if(request!=pending)return;
                        pending=null;read.IsEnabled=true;read.Opacity=1;
                        if(app.processView!=this || !Page.IsVisible || !app.Running)return;
                        if(result==null){status.Text="Could not read processes. Try again.";return;}
                        app.ShowProcessRows(result.Names.ToArray(),result.Cpu.ToArray(),result.Bytes.ToArray());
                    }));
                });
            }
            public void Clear(){
                if(pending!=null){pending.Cancel();pending=null;}
                names=null;cpu=null;bytes=null;
                filter.Clear();rows.Children.Clear();
                read.IsEnabled=true;read.Opacity=1;
                status.Text="No snapshot yet";
            }
            public void Display(string[] names,double[] cpu,long[] bytes){
                this.names=names;this.cpu=cpu;this.bytes=bytes;
                status.Text="Snapshot  \u00b7  "+DateTime.Now.ToString("T")+"  \u00b7  "+names.Length+" processes";
                Render();
            }
            void Render(){
                rows.Children.Clear();
                if(names==null)return;
                string query=filter.Text.Trim();
                var matches=Enumerable.Range(0,names.Length).Where(i=>names[i].IndexOf(query,StringComparison.OrdinalIgnoreCase)>=0);
                var sorted=order==0?matches.OrderBy(i=>names[i],StringComparer.OrdinalIgnoreCase):
                    matches.OrderByDescending(i=>order==1?cpu[i]:bytes[i]).ThenBy(i=>names[i],StringComparer.OrdinalIgnoreCase);
                int index=0;
                foreach(int i in sorted.Take(12)){
                    var line=Line();
                    line.Background=B(index%2==0?app.Surface:app.Night?"#DB392C47":"#FDECF6");
                    var label=app.Text(names[i],14,true);label.Tag="Process row "+index;
                    label.Margin=new Thickness(8,7,4,7);label.ToolTip=app.Hint(names[i]);line.Children.Add(label);
                    var value=app.Text(cpu[i]<0?"\u2014":Percent(cpu[i]),14,true);
                    var memory=app.Text(bytes[i]>=1073741824? (bytes[i]/1073741824d).ToString("0.0")+" GiB":
                        (bytes[i]/1048576d).ToString("0.0")+" MiB",14,true);
                    value.TextAlignment=memory.TextAlignment=TextAlignment.Center;
                    Grid.SetColumn(value,1);Grid.SetColumn(memory,2);
                    line.Children.Add(value);line.Children.Add(memory);rows.Children.Add(line);index++;
                }
                if(index==0)rows.Children.Add(app.TaskText(names.Length==0?"No processes available.":"No matching processes.",14,true));
            }
        }
    }
}
