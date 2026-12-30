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
        // Only aggregate readings are retained. A long pause starts a new live range
        // so a chart or a five-reading median never bridges a hidden interval.
        sealed class TaskReading {
            internal DateTime At;
            internal double Cpu,Ram,Host,Private,Used,Total;
        }
        sealed class TaskSeries {
            internal const int Window=5;
            internal readonly List<TaskReading> Samples=new List<TaskReading>();
            internal int Range=20;
            internal TaskReading Baseline;
            internal int Collected;
            internal TaskReading Latest {get{return Samples.Count==0?null:Samples[Samples.Count-1];}}
            internal int Visible {get{return Math.Min(Range,Samples.Count);}}
            internal void Break(){
                Samples.Clear();Collected=0;
            }
            internal void Add(DateTime at,double cpu,double ram,double host,double mib,double used,double total){
                if(Latest!=null && (at<=Latest.At || (at-Latest.At).TotalSeconds>5))Break();
                Samples.Add(new TaskReading{At=at,Cpu=cpu,Ram=ram,Host=host,Private=mib,Used=used,Total=total});
                if(Samples.Count>40)Samples.RemoveAt(0);
                Collected=Math.Min(Window,Collected+1);
            }
            static double Median(double[] values){
                if(values.Any(x=>Double.IsNaN(x)||Double.IsInfinity(x)))return Double.NaN;
                Array.Sort(values);
                return values[Window/2];
            }
            internal TaskReading Recent(){
                if(Collected<Window)return null;
                var last=Samples.Skip(Samples.Count-Window).ToArray();
                return new TaskReading {At=Latest.At,
                    Cpu=Median(last.Select(m=>m.Cpu).ToArray()),
                    Used=Median(last.Select(m=>m.Used).ToArray()),
                    Host=Median(last.Select(m=>m.Host).ToArray()),
                    Private=Median(last.Select(m=>m.Private).ToArray())};
            }
            internal bool Pin(){
                var set=Recent();
                if(set==null || Baseline!=null)return false;
                Baseline=set;Collected=0;return true;
            }
            internal void Clear(){
                Baseline=null;Collected=Math.Min(Window,Samples.Count);
            }
        }
        readonly TaskSeries taskSeries=new TaskSeries();
        sealed class Trend : FrameworkElement {
            readonly TaskSeries series;
            readonly bool cpu;
            readonly Pen stroke,rule;
            public Trend(TaskSeries data,bool isCpu,Brush accent,Brush guide){
                series=data;cpu=isCpu;stroke=new Pen(accent,2.2);rule=new Pen(guide,1);
                Height=40;Margin=new Thickness(0,6,0,7);IsHitTestVisible=false;
            }
            protected override void OnRender(DrawingContext context){
                double width=Math.Max(0,ActualWidth-8),height=Math.Max(0,ActualHeight-8);
                for(int i=0;i<=2;i++){
                    double y=4+i*height/2;
                    context.DrawLine(rule,new Point(0,y),new Point(ActualWidth,y));
                }
                Point? previous=null;
                int start=series.Samples.Count-series.Visible;
                for(int i=0;i<series.Visible;i++){
                    var frame=series.Samples[start+i];
                    double value=cpu?frame.Cpu:frame.Ram;
                    if(Double.IsNaN(value)){previous=null;continue;}
                    var p=new Point(4+width*(series.Range-series.Visible+i)/(series.Range-1),4+height*(1-value/100));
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
                Graph=new Trend(taskSeries,cpu,B(color),B(Night?"#65516D":"#E5D7E3")),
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
        // Reuse the desktop tick. The process view never reads the aggregate series.
        void StartReadings(Action<TaskReading> display){
            Times last=Times.Read();
            TimeSpan previous;
            using(var p=Process.GetCurrentProcess())previous=p.TotalProcessorTime;
            var period=Stopwatch.StartNew();
            Action<bool> update=initial=>{
                var memory=new MemoryInfo {Length=(uint)Marshal.SizeOf(typeof(MemoryInfo))};
                var point=new TaskReading {At=DateTime.UtcNow, Ram=Double.NaN,Used=Double.NaN,
                    Total=Double.NaN,Cpu=Double.NaN,Host=Double.NaN};
                if(GlobalMemoryStatusEx(ref memory) && memory.Total>0 && memory.Available<=memory.Total){
                    double bytes=memory.Total-memory.Available;
                    point.Ram=100*bytes/memory.Total;
                    point.Used=bytes/1073741824d;
                    point.Total=memory.Total/1073741824d;
                }
                var current=Times.Read();
                using(var p=Process.GetCurrentProcess()){
                    var now=p.TotalProcessorTime;
                    point.Private=p.PrivateMemorySize64/1048576d;
                    if(period.Elapsed.TotalSeconds>5 || (taskSeries.Latest!=null && (point.At-taskSeries.Latest.At).TotalSeconds>5)){
                        taskSeries.Break();
                        if(period.Elapsed.TotalSeconds>5)initial=true;
                    }
                    if(!initial){
                        point.Cpu=current.BusySince(last);
                        point.Host=Math.Min(100,Math.Max(0,100*(now-previous).TotalMilliseconds/(Math.Max(1,period.Elapsed.TotalMilliseconds)*Environment.ProcessorCount)));
                        AppendReading(usage,point.Host);AppendReading(allocations,point.Private);
                        taskSeries.Add(point.At,point.Cpu,point.Ram,point.Host,point.Private,point.Used,point.Total);
                    }
                    previous=now;last=current;period.Restart();
                }
                display(point);
            };
            update(true);
            sample=()=>update(false);
        }

        void MonitorCards(Panel body){
            var cards=new UniformGrid {Columns=2};
            cards.SizeChanged+=delegate {cards.Columns=cards.ActualWidth<365?1:2;};
            var cpu=MetricCard(cards,true);
            var ram=MetricCard(cards,false);
            body.Children.Add(cards);
            var range=new WrapPanel();
            var title=TaskText("Trend length   ",13,true);
            title.Margin=new Thickness(6,0,0,0);range.Children.Add(title);
            body.Children.Add(range);
            var detail=TaskText("");
            detail.Tag="History span";
            detail.Margin=new Thickness(6,3,6,0);body.Children.Add(detail);
            var description=TaskText("Graphs use 0\u2013100%. Stellar includes its PowerShell host. Memory shows private bytes.");
            description.Margin=new Thickness(6,3,6,2);body.Children.Add(description);
            var lengths=new[]{10,20,40};
            var choices=new List<Button>();
            Action refresh=()=>{
                cpu.Graph.InvalidateVisual();ram.Graph.InvalidateVisual();
                for(int i=0;i<choices.Count;i++)
                    choices[i].Background=B(lengths[i]==taskSeries.Range?Selection:Night?"#C03C304C":"#80FFFFFF");
                int n=taskSeries.Visible;
                if(n==0){
                    detail.Text="Waiting for the first CPU reading. Keep this window active.";
                    return;
                }
                var first=taskSeries.Samples[taskSeries.Samples.Count-n].At.ToLocalTime();
                detail.Text=n+" / "+taskSeries.Range+" readings   \u00b7   "+first.ToString("T")+" \u2013 "+taskSeries.Latest.At.ToLocalTime().ToString("T");
            };
            foreach(int length in lengths){
                var b=Btn("History "+length,length.ToString(),()=>{taskSeries.Range=length;refresh();});
                b.ToolTip=Hint("Show up to "+length+" readings, about two seconds apart");
                choices.Add(b);range.Children.Add(b);
            }
            StartReadings(point=>{
                cpu.Value.Text=Double.IsNaN(point.Host)?"Sampling\u2026":Percent(point.Cpu);
                cpu.Host.Text="Stellar   "+(Double.IsNaN(point.Host)?"\u2026":Percent(point.Host));
                ram.Value.Text=Percent(point.Ram);
                ram.Detail.Text=Double.IsNaN(point.Used)?"Physical RAM":point.Used.ToString("0.0")+" / "+point.Total.ToString("0.0")+" GiB";
                ram.Host.Text="Stellar   "+point.Private.ToString("0.0")+" MiB";
                refresh();
            });
        }

        static string ReadingValue(double value,string unit,bool change){
            if(Double.IsNaN(value))return "\u2014";
            var rounded=Math.Round(value,1);
            return (change && rounded>0?"+":"")+(rounded==0?"0.0":rounded.ToString("0.0"))+unit;
        }
        void Comparison(Panel body){
            var strip=new WrapPanel();
            var status=TaskText("",14,true);status.Tag="Compare progress";
            var tip=TaskText("Pin five readings, then change one thing. Compare the next five while Stellar is active. Samples and baseline stay in memory.");
            tip.Margin=new Thickness(6,5,6,6);body.Children.Add(tip);
            body.Children.Add(strip);body.Children.Add(status);
            status.Margin=new Thickness(6,5,6,6);
            var grid=new Grid {Margin=new Thickness(3)};
            for(int c=0;c<4;c++)grid.ColumnDefinitions.Add(new ColumnDefinition{Width=new GridLength(c==0?1.26:1,GridUnitType.Star)});
            var cells=new TextBlock[5,4];
            string[] columns={"Metric","Baseline","Recent","Change"};
            string[] metrics={"","PC CPU","PC RAM","Stellar CPU","Stellar RAM"};
            for(int r=0;r<5;r++){
                grid.RowDefinitions.Add(new RowDefinition{Height=GridLength.Auto});
                var band=Box(r==0?Wash:r%2==0?Surface:Night?"#DB392C47":"#FDECF6",9,0);
                band.BorderThickness=new Thickness(0);band.Margin=new Thickness(0,1,0,1);
                Grid.SetRow(band,r);Grid.SetColumnSpan(band,4);grid.Children.Add(band);
                for(int c=0;c<4;c++){
                    var cell=TaskText(r==0?columns[c]:c==0?metrics[r]:"",r==0?13:14,c==0||r==0||c==3);
                    cell.Margin=new Thickness(5,7,5,7);
                    if(c>0)cell.TextAlignment=TextAlignment.Center;
                    if(c==3 && r>0)cell.Foreground=B(Night?"#FFBEDD":"#67305D");
                    cell.Tag="Compare "+r+" "+c;
                    Grid.SetRow(cell,r);Grid.SetColumn(cell,c);grid.Children.Add(cell);
                    cells[r,c]=cell;
                }
            }
            body.Children.Add(grid);
            var note=TaskText("Five-reading medians. CPU differences use percentage points (pp). PC RAM is physical memory in use. Stellar RAM is private memory. A dash means unavailable.");
            note.Margin=new Thickness(6,6,6,0);body.Children.Add(note);
            Action refresh=null;
            var pin=Btn("Pin baseline","Pin baseline",()=>{
                if(taskSeries.Latest!=null && (DateTime.UtcNow-taskSeries.Latest.At).TotalSeconds>5)taskSeries.Break();
                taskSeries.Pin();refresh();
            },true);
            var clear=Btn("Clear baseline","Clear baseline",()=>{taskSeries.Clear();refresh();});
            strip.Children.Add(pin);strip.Children.Add(clear);
            refresh=()=>{
                var a=taskSeries.Baseline;
                var b=taskSeries.Recent();
                pin.IsEnabled=a==null && b!=null;
                clear.IsEnabled=a!=null;
                pin.Opacity=pin.IsEnabled?1:.55;clear.Opacity=clear.IsEnabled?1:.55;
                status.Text=a==null?(b==null?"Gathering baseline   "+taskSeries.Collected+" / 5":"Five readings ready. Pin this baseline."):
                    "Pinned "+a.At.ToLocalTime().ToString("T")+"   \u00b7   "+(b==null?"New readings   "+taskSeries.Collected+" / 5":"Recent "+b.At.ToLocalTime().ToString("T"));
                Func<TaskReading,double[]> values=m=>m==null?new[]{Double.NaN,Double.NaN,Double.NaN,Double.NaN}:new[]{m.Cpu,m.Used,m.Host,m.Private};
                var left=values(a);var right=values(b);
                string[] units={"%"," GiB","%"," MiB"};
                for(int i=0;i<4;i++){
                    cells[i+1,1].Text=ReadingValue(left[i],units[i],false);
                    cells[i+1,2].Text=ReadingValue(right[i],units[i],false);
                    cells[i+1,3].Text=ReadingValue(right[i]-left[i],units[i]=="%"?" pp":units[i],true);
                }
            };
            StartReadings(point=>refresh());
        }

        ProcessView processView;
        bool taskOverview,openTemperatures;
        void ShowThermals(){
            if(!Running){Notice("Resume Stellar to use temperature readings.");return;}
            var previous=temperatures;
            openTemperatures=true;
            try{Open(Tasks);}finally{openTemperatures=false;}
            if(temperatures!=null && temperatures==previous)temperatures.Refresh();
        }
        void Monitor(Panel body){
            EndThermals();
            if(processView!=null){processView.Clear();processView=null;}
            var tabs=new WrapPanel();body.Children.Add(tabs);
            var page=new StackPanel();body.Children.Add(page);
            Action<int> select=null;
            var overview=Btn("Task overview","Overview",()=>select(0));
            var processes=Btn("Top processes","Top processes",()=>select(1));
            var compare=Btn("Compare readings","Compare",()=>select(2));
            var heat=Btn("Show temperatures","Show temperatures",()=>select(3));
            var gearLink=Btn("Task gear","Gear check",ShowGear);
            gearLink.ToolTip=Hint("Open or refresh Game Room audio, display and space   Ctrl+Shift+G");
            foreach(var button in new[]{overview,processes,compare,heat,gearLink}){
                button.Padding=new Thickness(7,5,7,5);
                tabs.Children.Add(button);
                if(button!=overview && !Running){button.IsEnabled=false;button.Opacity=.55;}
            }
            select=tab=>{
                if(tab!=0 && !Running)return;
                taskOverview=tab==0;
                EndThermals();
                if(processView!=null){processView.Clear();processView=null;}
                page.Children.Clear();sample=null;
                var inactive=B(Night?"#C03C304C":"#80FFFFFF");
                overview.Background=tab==0?B(Selection):inactive;
                processes.Background=tab==1?B(Selection):inactive;
                compare.Background=tab==2?B(Selection):inactive;
                heat.Background=tab==3?B(Selection):inactive;
                if(tab==3){temperatures=new ThermalPanel(this,page);return;}
                if(tab==1){processView=new ProcessView(this,page);return;}
                if(tab==2){Comparison(page);return;}
                if(Running && IsShown(Tasks))MonitorCards(page);
                else page.Children.Add(TaskText("Readings are paused. Choose Resume on the taskbar to see PC usage and processes.",14,true));
                MonitorWindows(page);
            };
            body.IsVisibleChanged+=delegate {
                if(!body.IsVisible && temperatures!=null && temperatures.Page==page)EndThermals();
                if(!body.IsVisible && processView!=null && processView.Page==page){
                    processView.Clear();processView=null;
                }
            };
            select(openTemperatures && Running?3:0);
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
