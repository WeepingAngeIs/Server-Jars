using System;
using System.Linq;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Input;
using System.Windows.Media;

namespace Stellar {
    public sealed partial class Workspace {
        const string StartPanel="Start";
        static double Clamp(double value,double low,double high) {return Math.Max(low,Math.Min(high,value));}
        string PlacementKey(string name) {return name=="App"?PictureKey(name):name;}
        Border PanelFor(string name) {return name==StartPanel?start:frames[name];}
        double PaddingForFrames {get{return prefs.Flowers?40:0;}}
        Rect WorkArea() {
            double x=PaddingForFrames;
            // Preserve tool access on very short work areas. Never save these
            // display-only adjustments over a larger screen's placement.
            double y=Math.Min(x,Math.Max(24,(windows.ActualHeight-238)/2));
            return new Rect(x,y,Math.Max(1,windows.ActualWidth-2*x),Math.Max(1,windows.ActualHeight-2*y));
        }
        static double MinPanelWidth(string name) {
            return name==Files?524:name==StartPanel?350:438;
        }
        Rect Limited(string name,Rect box) {
            var area=WorkArea();
            double w=Clamp(box.Width,Math.Min(area.Width,MinPanelWidth(name)),area.Width);
            double h=Clamp(box.Height,Math.Min(area.Height,238),area.Height);
            return new Rect(Clamp(box.Left,area.Left,area.Right-w),Clamp(box.Top,area.Top,area.Bottom-h),w,h);
        }
        bool Maximized(string name) {
            Placement saved;
            return prefs.Windows.TryGetValue(PlacementKey(name),out saved) && saved.Maximized;
        }
        // A side is a preference, not a pair of pixel coordinates. The saved
        // rectangle always belongs to the floating window, even through zooms.
        Rect SplitBox(Rect area,int side){
            double gap=prefs.Flowers?80:12;
            double width=Math.Floor((area.Width-gap)/2);
            // At desktop zoom levels that leave no room for two legible titles,
            // show one complete panel. Fit re-applies the split on enlargement.
            if(width<438)return area;
            return new Rect(side<0?area.Left:area.Right-width,area.Top,width,area.Height);
        }
        void Fit(string name) {
            if(windows.ActualWidth<=0 || windows.ActualHeight<=0)return;
            var f=PanelFor(name);
            var area=WorkArea();
            Placement saved;
            Rect box;
            if(prefs.Windows.TryGetValue(PlacementKey(name),out saved)) {
                box=saved.Maximized?area:saved.SnapSide!=0 && name!=StartPanel?SplitBox(area,saved.SnapSide):
                    Limited(name,new Rect(saved.X,saved.Y,saved.W,saved.H));
            } else {
                double w=(double)f.Tag;
                double h=name==StartPanel?534:name==GameRoom?608:name==SettingsPanel||name==Tasks?566:name==Options||name==Dates||name==Files?524:474;
                int index=frames.Keys.ToList().IndexOf(name);
                double x=name==StartPanel?(prefs.Flowers?44:20):(windows.ActualWidth-w)/2+index*18;
                double edge=prefs.Flowers?area.Top:4;
                double y=name==StartPanel?(prefs.Top?edge:windows.ActualHeight-h-edge):(windows.ActualHeight-h)/2+index*13;
                box=Limited(name,new Rect(x,y,w,h));
            }
            f.Width=box.Width;f.Height=box.Height;
            Canvas.SetLeft(f,box.X);Canvas.SetTop(f,box.Y);
        }
        Rect CurrentBox(string name) {
            var f=PanelFor(name);
            return new Rect(Canvas.GetLeft(f),Canvas.GetTop(f),f.Width,f.Height);
        }
        void Remember(string name,Rect rect,bool max) {
            prefs.Windows[PlacementKey(name)]=new Placement {X=rect.X,Y=rect.Y,W=rect.Width,H=rect.Height,Maximized=max};
            Fit(name);
        }
        void Zoom(string name) {
            Placement saved;
            if(prefs.Windows.TryGetValue(PlacementKey(name),out saved))saved.Maximized=!saved.Maximized;
            else Remember(name,CurrentBox(name),true);
            if(name==StartPanel)Menu(true);else Fill(name);
        }
        void SnapPanel(string name,int side){
            if(!IsShown(name))return;
            var key=PlacementKey(name);
            Placement saved;
            if(!prefs.Windows.TryGetValue(key,out saved)){
                if(side==0)return;
                Remember(name,CurrentBox(name),false);
                saved=prefs.Windows[key];
            }
            saved.SnapSide=side;
            if(saved.Maximized)Zoom(name);else Fit(name);
            if(side!=0 && CurrentBox(name).Width==WorkArea().Width)
                Notice("Widen Stellar or reduce interface size to see both sides.");
        }
        string FrontWindow(){
            return frames.Keys.Where(IsShown).OrderByDescending(k=>Panel.GetZIndex(frames[k])).FirstOrDefault();
        }
        void SwitchWindow(string name){
            if(!frames.ContainsKey(name))return;
            Menu(false);
            // Keep visible content, scroll offsets and snapshots intact.
            if(!IsShown(name))Open(name);
            else Panel.SetZIndex(frames[name],++front);
            UpdateLayout();
            frames[name].MoveFocus(new TraversalRequest(FocusNavigationDirection.First));
        }
        bool WindowShortcut(Key key,ModifierKeys modifiers){
            const ModifierKeys more=ModifierKeys.Control|ModifierKeys.Shift;
            if(key==System.Windows.Input.Key.Tab && (modifiers==ModifierKeys.Control || modifiers==more)){
                var names=frames.Keys.Where(IsShown).ToArray();
                if(names.Length==0)return false;
                int index=Array.IndexOf(names,FrontWindow());
                SwitchWindow(names[(index+(modifiers==more?-1:1)+names.Length)%names.Length]);
                return true;
            }
            if(modifiers!=more || start.IsVisible || Keyboard.FocusedElement is TextBoxBase)return false;
            var name=FrontWindow();
            if(name==null)return false;
            switch(key){
                case System.Windows.Input.Key.Left: SnapPanel(name,-1);break;
                case System.Windows.Input.Key.Right: SnapPanel(name,1);break;
                case System.Windows.Input.Key.Up: if(!Maximized(name))Zoom(name);break;
                case System.Windows.Input.Key.Down: if(Maximized(name))Zoom(name);else SnapPanel(name,0);break;
                default:return false;
            }
            return true;
        }
        ContextMenu WindowCommands(string name){
            var menu=PopupMenu();
            menu.Opened+=delegate {
                menu.Items.Clear();
                menu.MaxHeight=Math.Max(150,Math.Min(SystemParameters.WorkArea.Height,ActualHeight)-24);
                Placement p;
                int side=prefs.Windows.TryGetValue(PlacementKey(name),out p)?p.SnapSide:0;
                bool max=Maximized(name);
                Entry(menu,"Snap left     Ctrl+Shift+\u2190",()=>SnapPanel(name,-1),!max && side<0);
                Entry(menu,"Snap right   Ctrl+Shift+\u2192",()=>SnapPanel(name,1),!max && side>0);
                if(!max)Entry(menu,"Maximize   Ctrl+Shift+\u2191",()=>Zoom(name),false);
                if(max || side!=0)Entry(menu,"Restore       Ctrl+Shift+\u2193",()=>{
                    if(max)Zoom(name);else SnapPanel(name,0);
                },false);
                if(frames.Count>1){
                    menu.Items.Add(Divider());
                    foreach(string id in frames.Keys){
                        string label=id=="App"?preview.Label:id;
                        Entry(menu,(IsShown(id)?"Switch to ":"Reopen ")+label,()=>SwitchWindow(id),id==name);
                    }
                }
            };
            return menu;
        }
        void Nudge(string name,string edge,double dx,double dy) {
            if(Maximized(name))return;
            Rect a=WorkArea(),b=CurrentBox(name);
            if(edge=="Move"){
                Placement p;
                if(prefs.Windows.TryGetValue(PlacementKey(name),out p) && p.SnapSide!=0){
                    double grab=Clamp((Mouse.GetPosition(PanelFor(name)).X-dx)/b.Width,0,1);
                    double width=Math.Min(p.W,a.Width);
                    b=new Rect(b.X+(b.Width-width)*grab,b.Y,width,p.H);
                }
                b.Offset(dx,dy);
            } else {
                double w=Math.Min(a.Width,MinPanelWidth(name)),h=Math.Min(a.Height,238);
                double l=edge.Contains("W")?Clamp(b.Left+dx,a.Left,b.Right-w):b.Left;
                double r=edge.Contains("E")?Clamp(b.Right+dx,b.Left+w,a.Right):b.Right;
                double t=edge.Contains("N")?Clamp(b.Top+dy,a.Top,b.Bottom-h):b.Top;
                double bottom=edge.Contains("S")?Clamp(b.Bottom+dy,b.Top+h,a.Bottom):b.Bottom;
                b=new Rect(new Point(l,t),new Point(r,bottom));
            }
            Remember(name,Limited(name,b),false);
        }
        Thumb Handle(string name,string edge,Cursor cursor) {
            var face=new FrameworkElementFactory(typeof(Border));
            face.SetValue(Border.BackgroundProperty,Brushes.Transparent);
            var thumb=new Thumb {Template=new ControlTemplate(typeof(Thumb)){VisualTree=face},
                Cursor=cursor,Focusable=false,Tag=(edge=="Move"?"Move "+name:"Resize "+name+" "+edge)};
            System.Windows.Automation.AutomationProperties.SetName(thumb,(string)thumb.Tag);
            thumb.DragDelta+=(s,e)=>Nudge(name,edge,e.HorizontalChange,e.VerticalChange);
            if(edge=="Move")thumb.PreviewMouseLeftButtonDown+=(s,e)=>{
                if(e.ClickCount==2){e.Handled=true;Zoom(name);}
            };
            return thumb;
        }
        void Grips(string name) {
            if(Maximized(name))return;
            var host=(Grid)PanelFor(name).Child;
            var grips=new Grid {Tag="Resize handles"};
            foreach(var edge in new[]{"N","S","W","E","NW","NE","SW","SE"}) {
                bool corner=edge.Length==2;
                var cursor=corner?(edge=="NW"||edge=="SE"?Cursors.SizeNWSE:Cursors.SizeNESW):
                    (edge=="N"||edge=="S"?Cursors.SizeNS:Cursors.SizeWE);
                var grip=Handle(name,edge,cursor);
                if(edge.Contains("W")||edge.Contains("E")) {
                    grip.Width=corner?17:8;
                    grip.HorizontalAlignment=edge.Contains("W")?HorizontalAlignment.Left:HorizontalAlignment.Right;
                }
                if(edge.Contains("N")||edge.Contains("S")) {
                    grip.Height=corner?17:8;
                    grip.VerticalAlignment=edge.Contains("N")?VerticalAlignment.Top:VerticalAlignment.Bottom;
                }
                grips.Children.Add(grip);
            }
            host.Children.Add(grips);
        }
        UIElement TitleRow(string name) {
            bool menu=name==StartPanel,max=Maximized(name);
            var line=new DockPanel();
            var actions=Row();
            actions.Children.Add(PictureButton(name,line));
            if(!menu){
                Button arrange=null;
                arrange=Btn("Window menu "+name,Glyph("\uE8A9",14),()=>{
                    var choices=arrange.ContextMenu;
                    choices.PlacementTarget=arrange;
                    choices.Placement=PlacementMode.Bottom;
                    choices.IsOpen=true;
                });
                arrange.ContextMenu=WindowCommands(name);
                arrange.ToolTip=Hint("Snap or switch windows   \u00b7   Ctrl+Tab");
                line.SizeChanged+=delegate {arrange.Visibility=line.ActualWidth>=458?Visibility.Visible:Visibility.Collapsed;};
                actions.Children.Add(arrange);
            }
            var minimize=Btn("Minimize "+name,Glyph("\uE921",12),()=>{if(menu)Menu(false);else Minimize(name);});
            minimize.ToolTip=Hint("Minimize");
            actions.Children.Add(minimize);
            var zoom=Btn((max?"Restore ":"Maximize ")+name,Glyph(max?"\uE923":"\uE922",12),()=>Zoom(name));
            zoom.ToolTip=Hint(max?"Restore":"Maximize");
            actions.Children.Add(zoom);
            if(!menu) {
                var close=Btn("Close "+name,Glyph("\uE8BB",12),()=>ClosePanel(name));
                close.ToolTip=Hint("Close");actions.Children.Add(close);
            }
            DockPanel.SetDock(actions,Dock.Right);line.Children.Add(actions);
            var move=new Grid {Margin=new Thickness(menu?0:10,0,0,0)};
            var label=new DockPanel {IsHitTestVisible=false};
            label.Children.Add(Landscape.Flower(menu?26:22,Accent));
            string title=name=="App"?preview.Label:menu?"Stellar":name;
            label.Children.Add(Text("  "+title,menu?19:16,true));
            var handle=Handle(name,"Move",max?Cursors.Arrow:Cursors.SizeAll);
            if(!menu){
                handle.ContextMenu=WindowCommands(name);
                handle.ToolTip=Hint(title+"   \u00b7   Right-click to snap or switch");
            }
            move.Children.Add(label);move.Children.Add(handle);
            line.Children.Add(move);
            return line;
        }

        ContextMenu desktopMenu;
        void TileMenu(Button button,DeskItem app){
            var menu=PopupMenu();
            button.ContextMenu=menu;
            menu.Opened+=delegate {
                menu.Items.Clear();
                Entry(menu,"Open preview",()=>Preview(app),false);
                if(app.Label=="Documents")Entry(menu,"Open in File Explorer",()=>Native("Documents"),false);
                bool pinned=prefs.Pins[active.Name].Contains(app.Label);
                Entry(menu,pinned?"Unpin from taskbar":"Pin to taskbar",()=>Pin(app),false);
            };
        }
        ContextMenu DesktopCommands() {
            var menu=PopupMenu();
            var view=new MenuItem {Header="View",Foreground=B(ink),Background=B(Surface)};
            menu.Items.Add(view);
            foreach(string size in new[]{"Small","Medium","Large"}) {
                string value=size;
                Entry(menu,size+" icons",()=>SetIconSize(value),IconSize==size,view);
            }
            view.Items.Add(Divider());
            Entry(menu,"Align to grid",()=>{
                prefs.Free=!prefs.Free;
                if(!prefs.Free)prefs.Positions.Clear();
                DrawGrid();
            },!prefs.Free,view);
            Entry(menu,"Refresh",ReloadShortcuts,false);
            menu.Items.Add(Divider());
            Entry(menu,"Explorer",()=>Open(Files),false);
            Entry(menu,"Recycle Bin",()=>Native("Recycle Bin"),false);
            Entry(menu,"Settings",()=>Open(SettingsPanel),false);
            Entry(menu,quiet?"Resume Stellar":"Quiet mode",ToggleQuiet,quiet);
            Entry(menu,"Personalize",()=>Open(Options),false);
            Entry(menu,"Save layout",()=>Persist(false),false);
            return menu;
        }
        void OpenDesktopMenu() {
            Menu(false);
            var menu=DesktopCommands();
            desktopMenu=menu;
            menu.PlacementTarget=scene;menu.Placement=PlacementMode.MousePoint;menu.IsOpen=true;
        }
        void ReloadShortcuts() {
            try {store.Refresh(prefs);}
            catch {Notice("Cannot read the shortcut list. Kept the current desktop.");return;}
            var previous=active;
            active=store.Spaces.FirstOrDefault(s=>s.Name==previous.Name)??store.Spaces[0];
            if(frames.ContainsKey("App")){
                var next=active.Apps.FirstOrDefault(a=>a.Label==preview.Label);
                if(next==null||active.Name!=previous.Name)ClosePanel("App");else preview=next;
            }
            Redraw();
            Notice("Stellar shortcuts refreshed.");
        }
        string IconSize {get{return prefs.Compact?"Small":prefs.Large?"Large":"Medium";}}
        void SetIconSize(string value) {
            prefs.Compact=value=="Small";prefs.Large=value=="Large";
            DrawGrid();
            if(frames.ContainsKey(Options))Fill(Options);
        }
        void PlaceIcons() {
            // A wrapped taskbar leaves fewer rows of pixels. Reclaim the
            // decorative gaps around the grid while staying below the toolbar.
            if(scene.ActualHeight>0)
                icons.Margin=scene.ActualHeight<284?new Thickness(14,66,14,4):new Thickness(24,76,24,16);
            double width=icons.ActualWidth,height=icons.ActualHeight;
            if(width<1||height<1)return;
            double cellWidth=Math.Floor(width/6),cellHeight=Math.Floor(height/4);
            bool compact=cellHeight<76;
            foreach(Button button in icons.Children) {
                string key=Key(((string)button.Tag).Substring(5));
                int slot=prefs.Cells[key];
                Position point;
                bool free=prefs.Free && prefs.Positions.ContainsKey(key);
                point=free?prefs.Positions[key]:new Position{X=(slot/4+.5)/6,Y=(slot%4+.5)/4};
                // Canvas measures children without constraints. Reserve the
                // actual label and margins before sizing the icon in its cell.
                double gap=compact?1:3;
                button.Margin=new Thickness(gap);
                button.MaxWidth=Math.Max(34,cellWidth-2*gap);
                button.MaxHeight=Math.Max(1,cellHeight-2*gap);
                button.MinHeight=Math.Min(33,button.MaxHeight);
                var stack=(StackPanel)button.Content;
                var badge=(Border)stack.Children[0];
                var caption=(Border)stack.Children[1];
                caption.Margin=new Thickness(0,compact?2:6,0,0);
                caption.Padding=new Thickness(compact?1:3);
                caption.Measure(new Size(button.MaxWidth-2,Double.PositiveInfinity));
                double desired=prefs.Compact?32:prefs.Large?62:46;
                double side=Math.Max(12,Math.Min(desired,Math.Floor(button.MaxHeight-caption.DesiredSize.Height-3)));
                badge.Width=badge.Height=side;
                ((TextBlock)badge.Child).FontSize=Math.Max(9,side/2);
                button.Measure(new Size(width/6,height/4));
                double w=button.DesiredSize.Width,h=button.DesiredSize.Height;
                Canvas.SetLeft(button,Clamp(point.X*width-w/2,0,width-w));
                Canvas.SetTop(button,Clamp(point.Y*height-h/2,0,height-h));
            }
        }
        void DropIcon(string label,double x,double y) {
            double w=icons.ActualWidth,h=icons.ActualHeight;
            if(w<=0||h<=0||x<0||y<0||x>w||y>h||!prefs.Cells.ContainsKey(Key(label))) {PlaceIcons();return;}
            int cell=Math.Min(5,(int)(6*x/w))*4+Math.Min(3,(int)(4*y/h));
            if(prefs.Free)prefs.Positions[Key(label)]=new Position{X=x/w,Y=y/h};
            MoveIcon(label,cell);
        }
        void DragIcon(Button button,DeskItem app) {
            Point origin=new Point(),at=new Point();
            bool dragging=false;
            button.PreviewMouseLeftButtonDown+=(o,e)=>{
                origin=e.GetPosition(icons);at=e.GetPosition(button);
                Menu(false);
            };
            button.PreviewMouseMove+=(o,e)=>{
                if(!button.IsMouseCaptured || e.LeftButton!=MouseButtonState.Pressed)return;
                Point now=e.GetPosition(icons);
                if(!dragging && (now-origin).Length<6)return;
                dragging=true;button.Opacity=.78;Panel.SetZIndex(button,1);
                Canvas.SetLeft(button,now.X-at.X);Canvas.SetTop(button,now.Y-at.Y);
                e.Handled=true;
            };
            button.PreviewMouseLeftButtonUp+=(o,e)=>{
                if(!dragging)return;
                var p=e.GetPosition(icons);
                dragging=false;e.Handled=true;
                button.Opacity=1;Panel.SetZIndex(button,0);button.ReleaseMouseCapture();
                DropIcon(app.Label,p.X,p.Y);
            };
            button.LostMouseCapture+=delegate {
                if(!dragging)return;
                dragging=false;button.Opacity=1;Panel.SetZIndex(button,0);PlaceIcons();
            };
        }
    }
}
