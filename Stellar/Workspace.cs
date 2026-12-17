using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Linq;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Threading;
using System.Windows.Media.Effects;

namespace Stellar {
    public sealed partial class Workspace : Window {
        readonly LayoutFile store;
        internal Layout prefs;
        internal Space active;
        readonly Grid scene=new Grid {Background=Brushes.Transparent};
        readonly Canvas petals=new Canvas {IsHitTestVisible=false,ClipToBounds=true};
        readonly Canvas icons=new Canvas {Background=Brushes.Transparent,Margin=new Thickness(24,76,24,16)};
        readonly Canvas windows=new Canvas {ClipToBounds=true};
        readonly Dictionary<string,Border> frames=new Dictionary<string,Border>();
        readonly DispatcherTimer tick=new DispatcherTimer {Interval=TimeSpan.FromSeconds(2)};
        readonly Stopwatch activity=Stopwatch.StartNew();
        bool resting;
        readonly TextBlock clock,status;
        readonly Border dock=new WindowFrame {CornerRadius=new CornerRadius(22)}, start=new WindowFrame {CornerRadius=new CornerRadius(22)};
        readonly Border toast=Box("#FFFFF6FC",14,10);
        readonly DispatcherTimer hide=new DispatcherTimer {Interval=TimeSpan.FromSeconds(3)};
        static string[] accents={"#DF5286","#258E87","#8862C4"};
        static string[] washes={"#FFDAE9","#C7F2E6","#E9DCFF"};
        static string[] hues={"#F28DB8","#7CA1E1","#A48ADE","#49ACAB","#EE9667","#D27DBE"};
        internal const string Files="Explorer", Tasks="Task Manager", Options="Personalize";
        int front=1;
        bool confirm;
        Brush sky;
        int drawn=-1;
        Action sample;
        string currentFolder="Home";
        bool listMode;
        readonly string[] themes={"Sakura","Mint tea","Lilac"};
        static SolidColorBrush B(string color) { return Landscape.B(color); }
        TextBlock Text(string value,double size=14,bool bold=false) {
            return new TextBlock { Text=value,FontSize=size,Foreground=B(ink),VerticalAlignment=VerticalAlignment.Center,
                FontWeight=bold?FontWeights.SemiBold:FontWeights.Normal, TextTrimming=TextTrimming.CharacterEllipsis };
        }
        static Border Box(string fill,double radius,double pad) {
            return new Border { Background=B(fill),CornerRadius=new CornerRadius(radius),Padding=new Thickness(pad),
                BorderBrush=B("#BDFFFFFF"),BorderThickness=new Thickness(1) };
        }
        static void Shadow(UIElement e) {
            if(RenderCapability.Tier==0)return;
            e.Effect=new DropShadowEffect { Color=B("#58436E").Color, BlurRadius=18,ShadowDepth=4,Opacity=.22 };
        }
        static StackPanel Row() { return new StackPanel {Orientation=Orientation.Horizontal,VerticalAlignment=VerticalAlignment.Center}; }
        Button Btn(string name,object content,Action action,bool selected=false) {
            var b=new Button { Content=content, Tag=name,Cursor=Cursors.Hand,Margin=new Thickness(3),
                Foreground=B(ink),FontSize=13,FontWeight=FontWeights.SemiBold,MinHeight=33,MinWidth=34,
                Background=B(selected?Selection:Night?"#C03C304C":"#80FFFFFF"),Padding=new Thickness(10,5,10,5),
                HorizontalContentAlignment=HorizontalAlignment.Center };
            var border=new FrameworkElementFactory(typeof(Border));
            border.SetValue(Border.BackgroundProperty,new TemplateBindingExtension(Control.BackgroundProperty));
            border.SetValue(Border.CornerRadiusProperty,new CornerRadius(12));
            border.SetValue(Border.PaddingProperty,new TemplateBindingExtension(Control.PaddingProperty));
            if(Depth && !name.StartsWith("Open ")) {
                border.SetValue(Border.BorderThicknessProperty,new Thickness(0,1,0,1));
                border.SetValue(Border.BorderBrushProperty,new LinearGradientBrush(B(Night?"#584060":"#FFFFFF").Color,B(Night?"#291930":"#40BE588B").Color,90));
            }
            var presenter=new FrameworkElementFactory(typeof(ContentPresenter));
            presenter.SetValue(FrameworkElement.HorizontalAlignmentProperty,HorizontalAlignment.Center);
            presenter.SetValue(FrameworkElement.VerticalAlignmentProperty,VerticalAlignment.Center);
            border.AppendChild(presenter);
            var template=new ControlTemplate(typeof(Button)){VisualTree=border};
            foreach(var prop in new[]{UIElement.IsMouseOverProperty,UIElement.IsKeyboardFocusedProperty}) {
                var trigger=new Trigger {Property=prop,Value=true};
                trigger.Setters.Add(new Setter(Control.BackgroundProperty,B(Night?"#814E78":"#FFCAE0")));
                template.Triggers.Add(trigger);
            }
            b.Template=template;
            b.Click+=delegate { action(); };
            System.Windows.Automation.AutomationProperties.SetName(b,name);
            return b;
        }
        TextBlock Glyph(string value,double size=19) {
            var t=Text(value,size); t.FontFamily=new FontFamily("Segoe MDL2 Assets"); return t;
        }
        // Fixed WPF markup only. Theme colors are resources, never user-supplied markup.
        static readonly ControlTemplate floralBar=(ControlTemplate)System.Windows.Markup.XamlReader.Parse(@"
<ControlTemplate xmlns='http://schemas.microsoft.com/winfx/2006/xaml/presentation'
 xmlns:x='http://schemas.microsoft.com/winfx/2006/xaml' TargetType='ScrollBar'>
 <ControlTemplate.Resources>
  <ControlTemplate x:Key='Arrow' TargetType='RepeatButton'>
   <Border x:Name='Disc' CornerRadius='10' Background='{DynamicResource ButtonTint}' Margin='1'>
    <Path Stroke='{DynamicResource ArrowInk}' StrokeThickness='1.9' StrokeStartLineCap='Round' StrokeEndLineCap='Round'
     StrokeLineJoin='Round' Data='M0,4 L4,0 8,4' HorizontalAlignment='Center' VerticalAlignment='Center'/>
   </Border>
   <ControlTemplate.Triggers>
    <Trigger Property='IsMouseOver' Value='True'><Setter TargetName='Disc' Property='Background' Value='{DynamicResource OverTint}'/></Trigger>
    <Trigger Property='IsPressed' Value='True'><Setter TargetName='Disc' Property='Opacity' Value='.62'/></Trigger>
   </ControlTemplate.Triggers>
  </ControlTemplate>
  <ControlTemplate x:Key='Rail' TargetType='RepeatButton'>
   <Border Background='Transparent'/>
  </ControlTemplate>
 </ControlTemplate.Resources>
 <Border Margin='1,3' CornerRadius='12' Background='{DynamicResource RailTint}' Padding='1'>
  <Grid>
   <Grid.RowDefinitions><RowDefinition Height='22'/><RowDefinition/><RowDefinition Height='22'/></Grid.RowDefinitions>
   <RepeatButton x:Name='Up' Template='{StaticResource Arrow}' Command='ScrollBar.LineUpCommand' Focusable='False'
      AutomationProperties.Name='Scroll up'/>
   <Track x:Name='PART_Track' Grid.Row='1' Orientation='Vertical' IsDirectionReversed='True'>
    <Track.DecreaseRepeatButton>
     <RepeatButton Template='{StaticResource Rail}' Command='ScrollBar.PageUpCommand' Focusable='False' AutomationProperties.Name='Page up'/>
    </Track.DecreaseRepeatButton>
    <Track.Thumb>
     <Thumb x:Name='Slider' Cursor='Hand' Focusable='False' AutomationProperties.Name='Scroll position'>
      <Thumb.Template>
       <ControlTemplate TargetType='Thumb'>
        <Grid Background='Transparent' ClipToBounds='True'>
         <Border x:Name='Stem' Margin='4,1' CornerRadius='8' Background='{DynamicResource StemTint}'/>
         <Border x:Name='Charm' Width='20' Height='20' CornerRadius='10' BorderThickness='1'
          BorderBrush='{DynamicResource RimTint}' Background='{DynamicResource ButtonTint}'>
          <Image Width='16' Height='16' Source='{DynamicResource PetalImage}'/>
         </Border>
        </Grid>
        <ControlTemplate.Triggers>
         <Trigger Property='IsMouseOver' Value='True'><Setter TargetName='Stem' Property='Background' Value='{DynamicResource ArrowInk}'/></Trigger>
         <Trigger Property='IsDragging' Value='True'><Setter TargetName='Charm' Property='Background' Value='{DynamicResource OverTint}'/></Trigger>
        </ControlTemplate.Triggers>
       </ControlTemplate>
      </Thumb.Template>
     </Thumb>
    </Track.Thumb>
    <Track.IncreaseRepeatButton>
     <RepeatButton Template='{StaticResource Rail}' Command='ScrollBar.PageDownCommand' Focusable='False' AutomationProperties.Name='Page down'/>
    </Track.IncreaseRepeatButton>
   </Track>
   <RepeatButton x:Name='Down' Grid.Row='2' Template='{StaticResource Arrow}' Command='ScrollBar.LineDownCommand'
      RenderTransformOrigin='.5,.5' Focusable='False' AutomationProperties.Name='Scroll down'>
    <RepeatButton.RenderTransform><RotateTransform Angle='180'/></RepeatButton.RenderTransform>
   </RepeatButton>
  </Grid>
 </Border>
</ControlTemplate>");
        ScrollViewer Scroll(UIElement body) {
            var viewer=new ScrollViewer { Content=body,VerticalScrollBarVisibility=ScrollBarVisibility.Auto,
                HorizontalScrollBarVisibility=ScrollBarVisibility.Disabled };
            ScrollColors(viewer.Resources);
            return viewer;
        }
        void ScrollColors(ResourceDictionary resources) {
            resources["RailTint"]=B(Night?"#B41B1428":"#D4FFF7FC");
            resources["ButtonTint"]=B(Night?"#503652":"#FFE1EE");
            resources["ArrowInk"]=B(Night?"#FFDEF3":"#713055");
            resources["OverTint"]=B(Night?"#885178":"#FFB9D9");
            resources["RimTint"]=B(Night?"#FFC4EA":"#FFFFFFFF");
            resources["PetalImage"]=Landscape.Flower(16,Accent).Source;
            resources["StemTint"]=new LinearGradientBrush(B(Accent).Color,B(Night?"#C593EC":"#EEAAD4").Color,90);
            var style=new Style(typeof(ScrollBar));
            style.Setters.Add(new Setter(WidthProperty,26.0));
            style.Setters.Add(new Setter(Control.TemplateProperty,floralBar));
            resources[typeof(ScrollBar)]=style;
        }

        public Workspace(string directory) {
            store=new LayoutFile(directory);
            prefs=store.Read();
            clock=Text("",16,true);status=Text("",13,true);
            active=store.Spaces.Single(p=>p.Name==prefs.First);
            Title="Stellar Desktop";
            WindowStartupLocation=WindowStartupLocation.CenterScreen;
            Width=Math.Min(1120,SystemParameters.WorkArea.Width);
            Height=Math.Min(740,SystemParameters.WorkArea.Height);
            MinWidth=760; MinHeight=540;
            FontFamily=new FontFamily("Segoe UI"); UseLayoutRounding=true;
            var root=new DockPanel();
            Content=root;
            dock.Margin=new Thickness(14,10,14,10);
            Shadow(dock);
            root.Children.Add(dock); root.Children.Add(scene);
            scene.Children.Add(petals); scene.Children.Add(icons);
            scene.Children.Add(windows);
            var menuLayer=new Canvas();
            menuLayer.Children.Add(start);
            Shadow(start); start.Visibility=Visibility.Collapsed;
            scene.Children.Add(menuLayer);
            toast.Child=status; toast.HorizontalAlignment=HorizontalAlignment.Center;
            toast.VerticalAlignment=VerticalAlignment.Bottom; toast.Margin=new Thickness(4,4,4,12);
            toast.IsHitTestVisible=false; toast.Visibility=Visibility.Collapsed;
            scene.Children.Add(toast); hide.Tick+=delegate { toast.Visibility=Visibility.Collapsed;hide.Stop(); };
            tick.Tick+=delegate {
                if(!Running)return;
                Clock();CheckDay();
                if(IsActive && WindowState!=WindowState.Minimized && ++refreshTicks>=10){refreshTicks=0;ReadStatus();}
                if(IsActive && WindowState!=WindowState.Minimized && sample!=null && IsShown(Tasks)) sample();
                if(!resting && !prefs.Still && !prefs.Continuous && activity.Elapsed.TotalSeconds>=12) {
                    resting=true;Motion();
                }
            };
            Loaded+=delegate { UpdateActivity(); if(prefs.MenuFirst || previewStart) Menu(true);
                if(store.Blocked) Notice("Saved layout needs review. Original file left untouched."); };
            Activated+=delegate {activity.Restart();resting=false;Motion();
                if(Running && (DateTime.Now-readings.At).TotalSeconds>10)ReadStatus();};
            PreviewMouseMove+=delegate {Wake();};
            PreviewMouseDown+=delegate {if(quiet)toast.Visibility=Visibility.Collapsed;Wake();};
            PreviewMouseWheel+=delegate {Wake();};
            Deactivated+=delegate {Motion();};
            StateChanged+=delegate {UpdateActivity();};
            IsVisibleChanged+=delegate {UpdateActivity();};
            scene.SizeChanged+=delegate { Motion(); };
            windows.SizeChanged+=delegate {
                foreach(string name in frames.Keys)Fit(name);
                if(start.Visibility==Visibility.Visible)Fit(StartPanel);
            };
            icons.SizeChanged+=delegate {PlaceIcons();};
            scene.MouseRightButtonUp+=(s,e)=>{
                if(e.OriginalSource!=scene && e.OriginalSource!=icons)return;
                e.Handled=true;OpenDesktopMenu();
            };
            scene.MouseLeftButtonDown+=(s,e)=>{if(e.OriginalSource==scene || e.OriginalSource==icons)Menu(false);};
            PreviewKeyDown+=(s,e)=>{if(e.Key==System.Windows.Input.Key.F5){e.Handled=true;ReloadShortcuts();}};
            Closed+=delegate { closed=true;tick.Stop();hide.Stop();Landscape.Petals(petals,false); };
            PreviewKeyDown+=(sender,e)=>{Wake();if(Shortcut(e.Key,Keyboard.Modifiers))e.Handled=true;};
            windows.MouseDown+=delegate {Menu(false);};
            Redraw();
        }

        bool quiet;
        bool Running {get{return !closed && !quiet && IsLoaded && IsVisible && WindowState!=WindowState.Minimized;}}
        void UpdateActivity(){
            if(Running){
                if(!tick.IsEnabled){
                    activity.Restart();resting=false;refreshTicks=0;
                    Clock();CheckDay();ReadStatus();tick.Start();
                    if(IsShown(Tasks))Fill(Tasks);
                }
            } else {
                tick.Stop();hide.Stop();toast.Visibility=Visibility.Collapsed;sample=null;
                foreach(var f in frames.Values)f.BeginAnimation(OpacityProperty,null);
                start.BeginAnimation(OpacityProperty,null);
            }
            Motion();
        }
        void ToggleQuiet(){
            quiet=!quiet;
            Menu(false);UpdateActivity();
            if(quiet && IsShown(Tasks))Fill(Tasks);
            if(IsShown(SettingsPanel))Fill(SettingsPanel);
            Bar();
        }
        void Clock() { clock.Text=DateTime.Now.ToString("h:mm tt\nddd, MMM d"); }
        void Notice(string message) {
            status.Text=message;toast.Visibility=Visibility.Visible;hide.Stop();if(Running)hide.Start();
        }
        void Wake() {
            if(quiet)return;
            activity.Restart();
            if(resting) {resting=false;Motion();}
        }
        void Motion() { Landscape.Petals(petals,Running && CanAnimate && IsActive && !prefs.Still && !resting); }
        internal void Redraw() {
            int sceneStyle=prefs.Theme+(Night?3:0)+(Depth?6:0);
            if(drawn!=sceneStyle) {drawn=sceneStyle;sky=Landscape.Sky(prefs.Theme,Night,Depth);}
            ((Panel)Content).Background=sky;
            dock.Margin=prefs.Flowers?new Thickness(23,16,23,16):new Thickness(14,10,14,10);
            clock.Foreground=status.Foreground=B(ink);toast.Background=B(Surface);
            toast.BorderBrush=B(Wash);
            DockPanel.SetDock(dock,prefs.Top?Dock.Top:Dock.Bottom);
            var header=Box(Frost,18,3);
            header.ContextMenu=BorderMenu("Toolbar");
            header.BorderBrush=B(IsBlack("Toolbar")?"#000000":Night?"#594264":"#F9FFFFFF");
            header.BorderThickness=new Thickness(IsBlack("Toolbar")?3:1);
            header.HorizontalAlignment=HorizontalAlignment.Left;header.VerticalAlignment=VerticalAlignment.Top;
            header.Margin=new Thickness(24,14,0,0);
            var row=Row();
            row.Children.Add(Landscape.Flower(30,Accent));
            row.Children.Add(Btn("Spaces",active.Name+"   \u2304",()=>Menu(true)));
            row.Children.Add(Btn("Arrange","Arrange",()=>Open(Options)));
            var night=Btn("Night switch",Glyph(Night?"\uE706":"\uE708",16),()=>{prefs.Night=!Night;Redraw();});
            night.ToolTip=Hint(Night?"Use light mode":"Use dark mode");
            row.Children.Add(night);
            header.Child=row;
            if(scene.Children.Count>5) scene.Children.RemoveAt(2);
            scene.Children.Insert(2,header);
            DrawGrid();Bar();Motion();
            foreach(string key in frames.Keys.ToArray()) Fill(key);
            if(start.Visibility==Visibility.Visible) Menu(true);
        }
        string Key(string label){return active.Name+"|"+label;}
        internal void MoveIcon(string label,int cell) {
            if(cell<0||cell>=24|| !prefs.Cells.ContainsKey(Key(label))) return;
            int old=prefs.Cells[Key(label)];
            foreach(var other in active.Apps) {
                if(prefs.Cells[Key(other.Label)]==cell) {prefs.Cells[Key(other.Label)]=old;break;}
            }
            prefs.Cells[Key(label)]=cell;
            DrawGrid();
        }
        Border Badge(DeskItem item,double size) {
            int i=Array.IndexOf(active.Apps,item);
            string symbol;
            switch(item.Icon) {
                case "play": symbol="\uE768"; break;
                case "photo": symbol="\uEB9F"; break;
                case "music": symbol="\uE8D6"; break;
                case "art": symbol="\uE790"; break;
                case "code": symbol="\uE943"; break;
                case "camera": symbol="\uE722"; break;
                case "globe": symbol="\uE774"; break;
                case "games": symbol="\uE7FC"; break;
                case "sound": symbol="\uE7F6"; break;
                case "screen": symbol="\uE7F4"; break;
                case "chat": symbol="\uE8F2"; break;
                case "gear": symbol="\uE713"; break;
                case "file": symbol="\uE8A5"; break;
                default: symbol=new[]{"\uE8A5","\uEB9F","\uE768","\uE7FC","\uE790","\uE943","\uE713","\uE774"}[i%8];break;
            }
            var box=Box(hues[i%hues.Length],size*.31,0);
            box.Width=size;box.Height=size;
            var glyph=Glyph(symbol,size*.50);
            glyph.HorizontalAlignment=HorizontalAlignment.Center;glyph.Foreground=Brushes.White; box.Child=glyph;
            return box;
        }
        void DrawGrid() {
            icons.Children.Clear();
            foreach(var app in active.Apps) {
                var stack=new StackPanel {HorizontalAlignment=HorizontalAlignment.Center};
                var badge=Badge(app,prefs.Compact?34:46); Shadow(badge); stack.Children.Add(badge);
                var caption=Box(Frost,10,3);
                if(Night)caption.BorderBrush=B("#665175");
                caption.Margin=new Thickness(0,6,0,0);
                var label=Text(app.Label,12,true); label.Margin=new Thickness(4,0,4,0);
                caption.Child=label;stack.Children.Add(caption);
                var b=Btn("Open "+app.Label,stack,()=>Preview(app));
                b.ToolTip=Hint(app.Label+"  \u00b7  Drag to arrange"); b.Padding=new Thickness(1);
                b.Background=Brushes.Transparent; b.VerticalAlignment=VerticalAlignment.Center;
                DragIcon(b,app);
                TileMenu(b,app);
                icons.Children.Add(b);
            }
            PlaceIcons();
        }

        internal void Pin(DeskItem item) {
            var pins=prefs.Pins[active.Name];
            if(!pins.Remove(item.Label)) {
                if(pins.Count==6){Notice("Unpin a tile first. Six fit on the bar.");return;}
                pins.Add(item.Label);
            }
            Bar();if(start.IsVisible)Menu(true);
            if(frames.ContainsKey(Files) && currentFolder=="Home") Fill(Files);
        }
        void Bar() {
            var bar=new DockPanel();
            var right=Row();
            Tray(right);
            right.Children.Add(Landscape.Flower(22,Accent));
            DockPanel.SetDock(right,Dock.Right);bar.Children.Add(right);
            var row=Row();
            row.HorizontalAlignment=prefs.Left?HorizontalAlignment.Left:HorizontalAlignment.Center;
            var face=Row();face.Children.Add(Landscape.Flower(27,Accent));
            face.Children.Add(Text(" Start",14,true));
            row.Children.Add(Btn("Start",face,()=>Menu(!start.IsVisible),true));
            foreach(var name in new[]{Files,Tasks,Options}) {
                string id=name;
                var icon=id==Files?(UIElement)Landscape.Folder(29,Accent):Glyph(id==Tasks?"\uE9D9":"\uE713");
                var button=Btn(id,icon,()=>Toggle(id),IsShown(id));
                button.ToolTip=Hint(id);button.Padding=new Thickness(6,3,6,3);row.Children.Add(button);
            }
            row.Children.Add(Landscape.Flower(15,"#EF9FB9"));
            foreach(string label in prefs.Pins[active.Name]) {
                var item=active.Apps.Single(a=>a.Label==label);
                var b=Btn("Pinned "+label,Badge(item,29),()=>Preview(item),IsShown("App") && preview==item);
                b.Padding=new Thickness(2);b.ToolTip=Hint(label+"  \u00b7  Right-click for options");
                TileMenu(b,item);row.Children.Add(b);
            }
            if(frames.ContainsKey("App")){
                var restore=Btn("App window",Glyph("\uE8A7"),()=>Toggle("App"),IsShown("App"));
                restore.ToolTip=Hint("Preview window");row.Children.Add(restore);
            }
            bar.Children.Add(new Viewbox {Child=row,Stretch=Stretch.Uniform,StretchDirection=StretchDirection.DownOnly,
                HorizontalAlignment=row.HorizontalAlignment});Frame(dock,"Taskbar",bar);
        }
        internal void Choose(Space space) {
            active=space;Menu(false);ClosePanel("App");currentFolder="Home";Redraw();
        }
        internal void Menu(bool show) {
            bool entering=start.Visibility!=Visibility.Visible;
            start.Visibility=show?Visibility.Visible:Visibility.Collapsed;
            if(!show)return;
            var panel=new StackPanel();
            var page=new DockPanel();
            var brand=TitleRow(StartPanel);DockPanel.SetDock(brand,Dock.Top);page.Children.Add(brand);
            var spaces=new WrapPanel {Margin=new Thickness(0,12,0,12)};
            foreach(var s in store.Spaces) {
                var space=s;spaces.Children.Add(Btn("Space "+s.Name,s.Name,()=>Choose(space),space==active));
            }
            panel.Children.Add(spaces);
            var quick=new WrapPanel();
            foreach(string title in new[]{Files,Tasks,SettingsPanel,Options}){
                string name=title;var b=Btn("Start "+name,name,()=>Open(name));b.Padding=new Thickness(6,3,6,3);quick.Children.Add(b);
            }
            panel.Children.Add(quick);
            var caption=Text(active.Name+"   /   Apps",14,true);
            caption.Margin=new Thickness(5,14,0,6);panel.Children.Add(caption);
            foreach(var a in active.Apps) {
                var item=a;var line=new DockPanel();
                bool pinned=prefs.Pins[active.Name].Contains(a.Label);
                var pin=Btn("Pin "+a.Label,pinned?"Unpin":"Pin",()=>Pin(item),pinned);
                DockPanel.SetDock(pin,Dock.Right);line.Children.Add(pin);
                var content=Row();content.Children.Add(Badge(item,27));
                var label=Text("   "+a.Label,13,true); label.MaxWidth=172;content.Children.Add(label);
                var open=Btn("Menu "+a.Label,content,()=>Preview(item));
                line.Children.Add(open);panel.Children.Add(line);
            }
            var picture=ImageFor("Start");
            start.Tag=picture!=null && Portrait(PhotoStyle("Start"))?(prefs.Flowers?690.0:710.0):375.0;
            page.Children.Add(Scroll(panel));
            Fit(StartPanel);
            var inside=new Border {Child=page,Padding=new Thickness(prefs.Flowers?12:6,4,6,4)};
            Frame(start,StartPanel,Decorate(StartPanel,inside,picture));
            Grips(StartPanel);
            if(entering)EnterPanel(start);
        }

        internal bool IsShown(string key){return frames.ContainsKey(key)&&frames[key].Visibility==Visibility.Visible;}
        internal void Toggle(string name) {
            if(IsShown(name) && Panel.GetZIndex(frames[name])==front) Minimize(name);
            else Open(name);
        }
        void Minimize(string name) {
            if(name==Tasks)sample=null;
            frames[name].Visibility=Visibility.Collapsed;Bar();RefreshTasks();
        }
        internal void ClosePanel(string name) {
            if(!frames.ContainsKey(name))return;
            windows.Children.Remove(frames[name]);frames.Remove(name);
            if(name==Tasks) sample=null;
            if(name==SettingsPanel){checkedAt=null;wifiLink=null;}
            if(name==Options)confirm=false;
            Bar(); RefreshTasks();
        }
        DeskItem preview;
        void Preview(DeskItem item){preview=item;Open("App");}
        internal void Open(string name) {
            if(name==Dates)CheckDay();
            bool entering=!IsShown(name);
            Menu(false);
            Border f;
            if(!frames.TryGetValue(name,out f)){
                f=new WindowFrame {CornerRadius=new CornerRadius(21)};
                windows.Children.Add(f);frames[name]=f;
                f.PreviewMouseDown+=delegate {Panel.SetZIndex(f,++front);Menu(false);};
            }
            f.Visibility=Visibility.Visible;Panel.SetZIndex(f,++front);
            Fill(name); Bar(); if(name!=Tasks) RefreshTasks();
            if(entering)EnterPanel(f);
        }

        void Fill(string name) {
            var f=frames[name];
            var picture=ImageFor(name);
            double desired=(name==Files?682.0:name==Options?526.0:558.0)+
                (picture!=null && Portrait(PhotoStyle(name))?318:0);
            f.Tag=desired;Fit(name);
            var page=new DockPanel();
            var title=Box(Wash,14,2);
            if(Night)title.BorderBrush=B("#54405D");
            if(prefs.Flowers)title.Padding=new Thickness(17,3,17,2);
            title.Child=TitleRow(name);
            DockPanel.SetDock(title,Dock.Top);page.Children.Add(title);
            var body=new StackPanel {Margin=new Thickness(12,10,12,6)};
            if(name==Options) Customize(body);
            if(name==SettingsPanel)SystemPage(body);
            if(name==Dates)MonthPage(body);
            if(name==Files) Explore(body);
            if(name==Tasks) Monitor(body);
            if(name=="App") {
                var badge=Badge(preview,72);badge.Margin=new Thickness(0,40,0,14);
                body.Children.Add(badge);
                var t=Text(preview.Label,24,true); t.HorizontalAlignment=HorizontalAlignment.Center;body.Children.Add(t);
                t=Text("Preview only. This app has not been started."); t.HorizontalAlignment=HorizontalAlignment.Center;
                t.Margin=new Thickness(0,8,0,22);body.Children.Add(t);
                var pin=Btn("Change pin",prefs.Pins[active.Name].Contains(preview.Label)?"Unpin from taskbar":"Pin to taskbar",
                    ()=>{Pin(preview);Fill("App");},true);
                pin.HorizontalAlignment=HorizontalAlignment.Center;body.Children.Add(pin);
                if(preview.Label=="Documents")WindowsLinks(body,true);
            }
            var decorated=Decorate(name,Scroll(body),picture);
            if(picture!=null) decorated.Margin=new Thickness(0,7,0,0);
            page.Children.Add(decorated);
            Frame(f,name=="App"?PictureKey(name):name,page);
            Grips(name);
        }

        void Section(Panel parent,string name) {
            var t=Text(name,14,true);t.Margin=new Thickness(4,9,0,4);parent.Children.Add(t);
        }
        void Themes(Panel body) {
            var group=new UniformGrid {Rows=1,Columns=3};
            for(int i=0;i<3;i++) {
                int index=i;
                var face=Row();face.Children.Add(Landscape.Flower(21,accents[i]));
                face.Children.Add(Text("  "+themes[i],13,true));
                var b=Btn("Theme "+themes[i],face,()=>{prefs.Theme=index;Redraw();});
                b.Background=B(i==prefs.Theme?Wash:Night?"#382D48":"#FFF2F7");
                group.Children.Add(b);
            }
            body.Children.Add(group);
        }

        void Customize(Panel body) {
            Appearance(body);
            Section(body,"Garden theme");Themes(body);
            Section(body,"Taskbar and desktop");
            var choices=new WrapPanel();
            choices.Children.Add(Btn("Edge",prefs.Top?"Top":"Bottom",()=>{prefs.Top=!prefs.Top;Redraw();}));
            choices.Children.Add(Btn("Align",prefs.Left?"Left":"Centered",()=>{prefs.Left=!prefs.Left;Bar();Fill(Options);}));
            choices.Children.Add(Btn("Density",IconSize+" icons",()=>SetIconSize(prefs.Compact?"Large":prefs.Large?"Medium":"Small")));
            choices.Children.Add(Btn("Petals",prefs.Still?"Petals off":prefs.Continuous?"Petals on":"Petals auto",()=>{
                if(prefs.Still) {prefs.Still=false;prefs.Continuous=true;}
                else if(prefs.Continuous) prefs.Continuous=false;
                else prefs.Still=true;
                resting=false;activity.Restart();Motion();Fill(Options);
                if(frames.ContainsKey(SettingsPanel))Fill(SettingsPanel);
            }));
            body.Children.Add(choices);
            Section(body,"When Stellar opens");
            var group=new WrapPanel();
            foreach(var s in store.Spaces) {
                var space=s;
                group.Children.Add(Btn("First "+s.Name,s.Name,()=>{prefs.First=space.Name;Fill(Options);},s.Name==prefs.First));
            }
            group.Children.Add(Btn("Menu first",prefs.MenuFirst?"Show Start":"Show desktop",
                ()=>{prefs.MenuFirst=!prefs.MenuFirst;Fill(Options);},prefs.MenuFirst));
            body.Children.Add(group);
            Section(body,"Drag icons to move them. Right-click to pin or unpin.");
            var save=Row();
            save.Children.Add(Btn("Save","Save layout",()=>Persist(false),true));
            save.Children.Add(Btn("Reset",confirm?"Confirm reset":"Reset layout",()=>{
                if(confirm) Persist(true);else {confirm=true;Fill(Options);}
            }));
            if(confirm)save.Children.Add(Btn("Cancel","Cancel",()=>{confirm=false;Fill(Options);}));
            body.Children.Add(save);
            var help=Text("Changes last for this session until you save. Reset removes the saved layout.",12);
            help.TextWrapping=TextWrapping.Wrap;body.Children.Add(help);
        }
        void Persist(bool reset) {
            confirm=false;
            try {
                if(reset) {
                    store.Reset();images.Clear();prefs=store.Defaults();Choose(store.Spaces[0]);Notice("Original layout restored.");
                } else {store.Save(prefs);if(frames.ContainsKey(Options)) Fill(Options);Notice("Layout saved on this device.");}
            } catch { if(frames.ContainsKey(Options)) Fill(Options);Notice("Layout file changed or unavailable. No overwrite."); }
        }

        void Go(string folder) { currentFolder=folder;Fill(Files); }
        void Explore(Panel body) {
            WindowsLinks(body,true);
            Section(body,"Stellar collections   \u00b7   Preview");
            var tabs=new WrapPanel();
            foreach(string entry in new[]{"Home","Apps","Wallpapers"}) {
                string name=entry;
                var t=Row();t.Children.Add(Landscape.Flower(17,name==currentFolder?Accent:"#E6AAC7"));
                t.Children.Add(Text("  "+name,13,true));
                tabs.Children.Add(Btn("Folder "+name,t,()=>Go(name),name==currentFolder));
            }
            body.Children.Add(tabs);
            var split=new DockPanel {Margin=new Thickness(0,12,0,0)};
            var side=Box(Night?"#BB201729":"#9CFFF0F6",13,6);side.Width=145;side.Margin=new Thickness(0,0,12,0);
            if(Night)side.BorderBrush=B("#725474");
            var nav=new StackPanel();Section(nav,"Spaces");
            foreach(var s in store.Spaces){
                var space=s;
                var t=Text(s.Name,13);t.MaxWidth=100;
                nav.Children.Add(Btn("Browse "+s.Name,t,()=>{Choose(space);Go("Apps");},s==active));
            }
            side.Child=nav;split.Children.Add(side);
            var main=new StackPanel();
            var crumb=new DockPanel();
            var mode=Btn("View",listMode?"Grid":"List",()=>{listMode=!listMode;Fill(Files);});
            DockPanel.SetDock(mode,Dock.Right);crumb.Children.Add(mode);
            var home=Btn("Go home",Glyph("\uE80F",16),()=>Go("Home"));
            crumb.Children.Add(home);
            crumb.Children.Add(Text("  /  "+active.Name+"  /  "+currentFolder,14,true));main.Children.Add(crumb);
            var contents=new UniformGrid { Columns=listMode?1:3, Margin=new Thickness(0,10,0,0) };
            if(currentFolder=="Home") {
                foreach(string group in new[]{"Apps","Wallpapers","Task Manager"}) {
                    string n=group;
                    contents.Children.Add(FolderTile(n,Landscape.Folder(53,Accent),()=>{if(n==Tasks)Open(n);else Go(n);}));
                }
            } else if(currentFolder=="Apps") {
                foreach(var a in active.Apps){
                    var app=a;contents.Children.Add(FolderTile(a.Label,Badge(a,38),()=>Preview(app)));
                }
            } else {
                for(int i=0;i<3;i++){
                    int index=i;
                    var tile=Box(washes[i],12,0);
                    tile.Width=76;tile.Height=48;tile.Background=Landscape.Sky(i,Night,Depth);
                    contents.Children.Add(FolderTile(themes[i],tile,()=>{prefs.Theme=index;Redraw();}));
                }
            }
            main.Children.Add(contents);
            if(currentFolder=="Home" && prefs.Pins[active.Name].Count>0){
                Section(main,"Pinned to your taskbar");
                var favorites=new UniformGrid {Columns=listMode?1:3};
                foreach(var pin in prefs.Pins[active.Name]) {
                    var app=active.Apps.Single(a=>a.Label==pin);
                    favorites.Children.Add(FolderTile(app.Label,Badge(app,32),()=>Preview(app)));
                }
                main.Children.Add(favorites);
            }
            split.Children.Add(main);body.Children.Add(split);
        }
        Button FolderTile(string name,FrameworkElement icon,Action click) {
            var stack=listMode?Row():new StackPanel();
            if(listMode){icon.Width=27;icon.Height=27;}
            icon.HorizontalAlignment=HorizontalAlignment.Center;stack.Children.Add(icon);
            var label=Text(name,13,true);label.Margin=new Thickness(5,5,5,4);
            label.MaxWidth=listMode?274:106;label.HorizontalAlignment=HorizontalAlignment.Center;
            stack.Children.Add(label);
            var b=Btn("Item "+name,stack,click);b.ToolTip=Hint(name);b.Background=B(Night?"#BE40304E":"#AAFFF1F8");return b;
        }

        void RefreshTasks() { if(IsShown(Tasks)) Fill(Tasks); }
        readonly List<double> usage=new List<double>(), allocations=new List<double>();
        void Chart(System.Windows.Shapes.Polyline graph,List<double> data,double value,double ceiling) {
            data.Add(value);
            if(data.Count>40)data.RemoveAt(0);
            var points=new PointCollection();
            for(int i=0;i<40;i++) {
                int index=data.Count-40+i;
                double v=index<0 ? 0 : data[index];
                points.Add(new Point(i*5,27-24*Math.Min(1,v/ceiling)));
            }
            graph.Points=points;
        }
        void MonitorCards(Panel body) {
            Section(body,"Stellar host   \u00b7   Live process readings");
            var metrics=new UniformGrid {Columns=2,Rows=1};
            var cpu=Text("Sampling...",21,true);var memory=Text("",21,true);
            var lines=new List<System.Windows.Shapes.Polyline>();
            foreach(TextBlock number in new[]{cpu,memory}) {
                var card=Box("#A8"+Wash.Substring(1),14,12);card.Margin=new Thickness(3);
                if(Night)card.BorderBrush=B("#6D536E");
                var stack=new StackPanel();
                var heading=Row();heading.Children.Add(Landscape.Flower(16,Accent));
                heading.Children.Add(Text(number==cpu?"  CPU share":"  Private memory",13,true));
                var graph=new System.Windows.Shapes.Polyline { Height=30,Width=198,
                    HorizontalAlignment=HorizontalAlignment.Left,Stroke=B(Accent),StrokeThickness=2,StrokeLineJoin=PenLineJoin.Round };
                lines.Add(graph);
                stack.Children.Add(heading);stack.Children.Add(number);stack.Children.Add(graph);
                card.Child=stack;metrics.Children.Add(card);
            }
            body.Children.Add(metrics);
            var span=Stopwatch.StartNew();
            TimeSpan last;
            using(var proc=Process.GetCurrentProcess()) {
                last=proc.TotalProcessorTime;
                memory.Text=(proc.PrivateMemorySize64/1048576d).ToString("0.0")+" MiB";
            }
            sample=delegate {
                using(var proc=Process.GetCurrentProcess()) {
                    TimeSpan now=proc.TotalProcessorTime;
                    double used=100*(now-last).TotalMilliseconds/(Math.Max(1,span.Elapsed.TotalMilliseconds)*Environment.ProcessorCount);
                    cpu.Text=Math.Min(100,Math.Max(0,used)).ToString("0.0")+" %";
                    double mib=proc.PrivateMemorySize64/1048576d;
                    memory.Text=mib.ToString("0.0")+" MiB";
                    Chart(lines[0],usage,used,Math.Max(5,Math.Max(used,usage.DefaultIfEmpty().Max())));
                    Chart(lines[1],allocations,mib,Math.Max(128,Math.Max(mib,allocations.DefaultIfEmpty().Max())));
                    last=now;span.Restart();
                }
            };
        }
        void Monitor(Panel body){
            if(Running && IsShown(Tasks))MonitorCards(body);
            else {sample=null;Section(body,"Stellar host   \u00b7   Sampling paused");}
            Section(body,"Preview windows");
            foreach(string key in frames.Keys.ToArray()) {
                string id=key;
                var row=new DockPanel();
                if(id!=Tasks){
                    var close=Btn("End preview "+id,"Close",()=>ClosePanel(id));
                    DockPanel.SetDock(close,Dock.Right);row.Children.Add(close);
                    var toggle=Btn("Manage "+id,IsShown(id)?"Minimize":"Restore",()=>{
                        if(IsShown(id))Minimize(id);else Open(id);
                    });
                    DockPanel.SetDock(toggle,Dock.Right);row.Children.Add(toggle);
                }
                var title=Text("  "+(id=="App"?preview.Label:id)+(IsShown(id)?"   \u00b7   Open":"   \u00b7   Minimized"),13);
                title.MinHeight=32;row.Children.Add(title);body.Children.Add(row);
            }
            var note=Text("Auto-scaled trends for this preview and its PowerShell host. Closing a preview window leaves Windows apps running.",12);
            note.TextWrapping=TextWrapping.Wrap;note.Margin=new Thickness(4,10,4,2);body.Children.Add(note);
        }
    }
}
