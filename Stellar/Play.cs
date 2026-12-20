using System;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;

namespace Stellar {
    public sealed partial class Workspace {
        readonly string catalogFolder;
        TextBox appSearch;
        internal Action<ProcessStartInfo> playRequest=Desktop.Launch;
        void AppSearch(Panel panel) {
            var search=Box(Wash,12,4);
            search.Margin=new Thickness(3,8,3,6);
            var field=new DockPanel();
            var icon=Glyph("\uE721",15);
            icon.Margin=new Thickness(6,0,8,0);
            field.Children.Add(icon);
            var input=new TextBox { Tag="Find apps", Background=Brushes.Transparent, Foreground=B(ink),
                CaretBrush=B(ink), BorderThickness=new Thickness(0), Padding=new Thickness(2,4,2,4),
                FontSize=14, MaxLength=50, VerticalContentAlignment=VerticalAlignment.Center };
            appSearch=input;
            System.Windows.Automation.AutomationProperties.SetName(input,"Find an app in any space");
            var placeholder=Text("Find an app    Ctrl+F",13);
            placeholder.Opacity=.84;placeholder.IsHitTestVisible=false;placeholder.Margin=new Thickness(4,0,0,0);
            var area=new Grid();area.Children.Add(placeholder);area.Children.Add(input);
            field.Children.Add(area);search.Child=field;panel.Children.Add(search);
            var results=new StackPanel();panel.Children.Add(results);
            Action render=()=>{
                results.Children.Clear();
                string query=input.Text.Trim();
                placeholder.Visibility=input.Text.Length==0?Visibility.Visible:Visibility.Collapsed;
                foreach(var space in store.Spaces){
                    if(query=="" && space!=active)continue;
                    var matches=space.Apps.Where(a=>a.Label.IndexOf(query,StringComparison.CurrentCultureIgnoreCase)>=0).ToList();
                    if(matches.Count==0)continue;
                    var caption=Text(space.Name+"   /   Apps",13,true);
                    caption.Margin=new Thickness(5,2,0,4);results.Children.Add(caption);
                    foreach(var item in matches){
                        var line=new DockPanel();
                        if(space==active){
                            bool pinned=prefs.Pins[active.Name].Contains(item.Label);
                            var pin=Btn("Pin "+item.Label,pinned?"Unpin":"Pin",()=>Pin(item),pinned);
                            DockPanel.SetDock(pin,Dock.Right);line.Children.Add(pin);
                        }
                        var content=new DockPanel();
                        content.Children.Add(space==active?(UIElement)Badge(item,25):Glyph("\uE8A7",17));
                        var label=Text(item.Label,13,true);label.Margin=new Thickness(9,0,0,0);content.Children.Add(label);
                        var open=Btn("Menu "+item.Label,content,()=>{if(space!=active)Choose(space);Preview(item);});
                        open.ToolTip=Hint(item.Label+"  \u00b7  "+space.Name);
                        open.HorizontalContentAlignment=HorizontalAlignment.Stretch;
                        line.Children.Add(open);results.Children.Add(line);
                    }
                }
                if(results.Children.Count==0)Section(results,"No matches. Try another name.");
            };
            input.TextChanged+=delegate {render();};
            input.PreviewKeyDown+=(s,e)=>{
                if(e.Key!=System.Windows.Input.Key.Enter)return;
                var match=results.Children.OfType<DockPanel>().SelectMany(p=>p.Children.OfType<Button>())
                    .FirstOrDefault(b=>((string)b.Tag).StartsWith("Menu "));
                if(match!=null)match.RaiseEvent(new RoutedEventArgs(Button.ClickEvent));
                e.Handled=true;
            };
            render();
        }

        // Only the exact profile and label from the local launcher catalog are eligible.
        // Validate the actual target at the user's request. Do not follow shortcuts here.
        Settings ReadLauncher() {
            string config=Path.Combine(catalogFolder,"Local.json");
            if(!File.Exists(config) || new FileInfo(config).Length>65536)return null;
            var session=Session.ForUser(Path.Combine(catalogFolder,"Stellar.ps1"));
            return session.Read(config,false);
        }
        Tile FindLaunch(string space,string label) {
            return MatchLaunch(ReadLauncher(),space,label);
        }
        static Tile MatchLaunch(Settings catalog,string space,string label){
            if(catalog==null)return null;
            var profile=catalog.Profiles.SingleOrDefault(p=>p.Name==space);
            if(profile==null)return null;
            return profile.Apps.SingleOrDefault(t=>t.Label==label && !t.SignIn && !t.Target.StartsWith("@",StringComparison.Ordinal));
        }
        void PlayControls(Panel body){
            string space=active.Name,label=preview.Label;
            Tile tile=null;
            string message="Preview only. No matching manual launch in this space.";
            try {tile=FindLaunch(space,label);}
            catch {message="Check the local launcher catalog. Nothing was started.";}
            if(tile!=null){
                string source=tile.Target.StartsWith("steam://")?"Steam":tile.Target.EndsWith(".lnk",StringComparison.OrdinalIgnoreCase)?"Windows shortcut":"Windows app";
                message=space+"   \u00b7   "+source;
            } else if(label=="Documents")message="Choose a Windows folder below.";
            var detail=Text(message,14);
            detail.TextWrapping=TextWrapping.Wrap;detail.TextAlignment=TextAlignment.Center;
            detail.Margin=new Thickness(6,7,6,12);body.Children.Add(detail);
            if(tile==null)return;
            Action<bool> launch=pause=>{
                try {
                    var current=FindLaunch(space,label);
                    if(current==null || current.Target!=tile.Target || space!=active.Name || label!=preview.Label){
                        detail.Text="The launch entry changed. Reopen this card to review it.";return;
                    }
                    playRequest(Desktop.Target(current));
                } catch {
                    detail.Text="Could not open the app. Check the original shortcut or installation.";return;
                }
                if(pause&&!quiet)ToggleQuiet();
                detail.Text="Request sent to Windows. Check the app to confirm it opened.";
                if(pause)WindowState=WindowState.Minimized;
            };
            var group=new WrapPanel {HorizontalAlignment=HorizontalAlignment.Center};
            group.Children.Add(Btn("Launch","Launch",()=>launch(false),true));
            var play=Btn("Launch quietly","Launch quietly",()=>launch(true));
            play.ToolTip=Hint("Send one launch request, then pause and minimize Stellar.");
            group.Children.Add(play);body.Children.Add(group);
            var note=Text("Launch quietly pauses and minimizes Stellar.",12);
            note.TextWrapping=TextWrapping.Wrap;note.TextAlignment=TextAlignment.Center;
            note.Margin=new Thickness(4,4,4,12);body.Children.Add(note);
        }

        static readonly int[] zoomLevels={90,100,110,125,150};
        TextBlock scaleLabel;
        double effectiveScale=1;
        void ApplyScale(){
            var viewport=(Grid)Content;
            if(viewport.ActualWidth<=0 || viewport.ActualHeight<=0)return;
            var desired=prefs.ScalePercent/100d;
            double scale=Math.Min(desired,Math.Min(viewport.ActualWidth/580d,viewport.ActualHeight/444d));
            scale=Math.Max(.1,scale);
            if(Math.Abs(scale-effectiveScale)>.0001){
                effectiveScale=scale;
                ((FrameworkElement)viewport.Children[0]).LayoutTransform=new ScaleTransform(scale,scale);
            }
            if(scaleLabel!=null)scaleLabel.Text=scale+.001<desired?
                "Fitted to "+Math.Round(100*scale)+"% for this window. Enlarge it for "+prefs.ScalePercent+"%.":
                "Ctrl + or \u2212 to adjust. Ctrl+0 resets the size.";
        }
        void StepScale(int step){
            int i=Array.IndexOf(zoomLevels,prefs.ScalePercent);
            ChangeScale(zoomLevels[Math.Max(0,Math.Min(zoomLevels.Length-1,i+step))]);
        }
        void ChangeScale(int value){
            prefs.ScalePercent=value;ApplyScale();
            if(IsShown(SettingsPanel))Fill(SettingsPanel);
        }
        void ScaleControls(Panel body){
            Section(body,"Interface size");
            var group=new WrapPanel();
            foreach(int value in zoomLevels)group.Children.Add(Btn("Scale "+value,value+"%",()=>ChangeScale(value),value==prefs.ScalePercent));
            body.Children.Add(group);
            scaleLabel=Text("",12);scaleLabel.TextWrapping=TextWrapping.Wrap;
            scaleLabel.Margin=new Thickness(4,2,0,6);body.Children.Add(scaleLabel);ApplyScale();
        }
    }

    // Keep the two groups legible when a narrow screen or a long pin list would shrink the icons.
    sealed class FlexibleDock : Panel {
        bool stacked;
        internal Action<bool> Compact;
        protected override Size MeasureOverride(Size available){
            Compact(available.Width<735);
            var tray=Children[0];var apps=Children[1];
            var natural=new Size(double.PositiveInfinity,double.PositiveInfinity);
            tray.Measure(natural);apps.Measure(natural);
            double width=tray.DesiredSize.Width+apps.DesiredSize.Width+6;
            stacked=width>available.Width && (apps.DesiredSize.Width*.84+tray.DesiredSize.Width+6)>available.Width;
            if(stacked){
                var line=new Size(available.Width,double.PositiveInfinity);
                tray.Measure(line);apps.Measure(line);
                return new Size(available.Width,tray.DesiredSize.Height+apps.DesiredSize.Height);
            }
            if(width>available.Width)apps.Measure(new Size(Math.Max(0,available.Width-tray.DesiredSize.Width-6),double.PositiveInfinity));
            return new Size(double.IsInfinity(available.Width)?width:available.Width,Math.Max(tray.DesiredSize.Height,apps.DesiredSize.Height));
        }
        protected override Size ArrangeOverride(Size final){
            var tray=Children[0];var apps=Children[1];
            double w=Math.Min(final.Width,tray.DesiredSize.Width);
            double h=stacked?apps.DesiredSize.Height:final.Height;
            apps.Arrange(new Rect(0,0,stacked?final.Width:Math.Max(0,final.Width-w-6),h));
            tray.Arrange(new Rect(stacked?(final.Width-w)/2:final.Width-w,stacked?h:0,w,stacked?tray.DesiredSize.Height:final.Height));
            return final;
        }
    }
}
