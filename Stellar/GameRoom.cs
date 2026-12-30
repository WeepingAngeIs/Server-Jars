using System;
using System.Linq;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Media;

namespace Stellar {
    public sealed partial class Workspace {
        const string GameRoom="Game Room";
        int roomPage;
        string roomSpace;
        bool picturesHidden;
        TextBlock roomStatus;

        void TogglePictures(){
            picturesHidden=!picturesHidden;
            if(picturesHidden)images.Clear();
            Redraw();
            Notice(picturesHidden?"Pictures hidden in Stellar. Ctrl+Shift+H brings them back.":"Pictures visible.");
        }
        void ShowRoomHelp(){roomPage=2;Open(GameRoom);}
        TextBlock RoomText(string value,double size=13,bool bold=false){
            var line=Text(value,size,bold);
            line.TextWrapping=TextWrapping.Wrap;
            line.Margin=new Thickness(5,3,5,3);
            return line;
        }
        // Vector mascot, readable at any interface scale. It never receives input.
        static Image RoomArt(){
            var group=new DrawingGroup();
            var inkPen=new Pen(B("#5F3862"),2.8){LineJoin=PenLineJoin.Round,StartLineCap=PenLineCap.Round,EndLineCap=PenLineCap.Round};
            using(var dc=group.Open()){
                Action<string,string> draw=(color,path)=>dc.DrawGeometry(B(color),null,Geometry.Parse(path));
                Action<double,double,double,string> dot=(x,y,r,c)=>dc.DrawEllipse(B(c),null,new Point(x,y),r,r);
                draw("#FFE786","M12,26 L15,35 22,38 15,40 12,49 9,40 2,38 9,35Z M134,40 L137,48 144,50 137,53 134,60 132,53 125,50 132,48Z");
                draw("#FFF8FD","M115,2 L118,10 124,12 118,14 115,22 113,14 107,12 113,10Z M24,4 L26,10 32,12 26,14 24,20 22,14 17,12 22,10Z");
                dc.DrawGeometry(B("#FFF6FA"),inkPen,Geometry.Parse("M36,35 L39,10 Q40,5 45,8 L58,19 Q73,14 89,19 L103,8 Q109,4 110,11 L112,35 C128,72 90,72 74,72 C33,72 22,55 36,35Z"));
                draw("#F4ABC3","M43,16 L52,22 42,27Z M95,22 L105,15 106,26Z");
                foreach(var x in new[]{57,91}){
                    dot(x,39,4,"#57365D");dot(x-1,38,1.3,"#FFFFFF");
                    dc.DrawEllipse(B("#FFB6CC"),null,new Point(x<74?48:100,46),6,3);
                }
                dc.DrawGeometry(null,inkPen,Geometry.Parse("M67,43 Q70,49 74,44 Q78,49 81,43 M38,46 L26,43 M37,51 L25,53 M110,46 L122,43 M111,51 L123,53"));
                for(int k=0;k<5;k++)dot(95+6*Math.Sin(k*2*Math.PI/5),24+6*Math.Cos(k*2*Math.PI/5),5,"#F3649A");
                dot(95,24,4,"#FFE483");
                dc.DrawGeometry(new LinearGradientBrush(B("#FFBDDD").Color,B("#B790ED").Color,90),inkPen,
                    Geometry.Parse("M48,60 Q52,55 60,56 L88,56 Q98,54 102,62 L109,81 Q109,94 99,89 L88,80 60,80 48,89 Q37,93 40,78Z"));
                dc.DrawGeometry(null,inkPen,Geometry.Parse("M52,69 L62,69 M57,64 L57,74"));
                dot(89,71,3,"#7C4785");dot(96,65,3,"#FFF5FC");
                draw("#FFF7FF","M75,73 C64,66 73,62 75,66 C80,61 85,67 75,73Z");
                foreach(var x in new[]{39,109})dc.DrawEllipse(B("#FFF5F9"),inkPen,new Point(x,65),8,7);
            }
            group.Freeze();
            return new Image {Source=new DrawingImage(group),Width=112,Height=72,IsHitTestVisible=false,Margin=new Thickness(2,2,8,2)};
        }
        void Room(Panel body){
            EndGear();
            roomStatus=null;
            if(roomSpace!="|" && !store.Spaces.Any(s=>s.Name==roomSpace))roomSpace=active.Name;
            var hero=Box(Surface,18,6);
            hero.Background=new LinearGradientBrush(B(Night?"#593355":"#FFDEEE").Color,B(Night?"#403667":"#E4DFFF").Color,15);
            hero.Margin=new Thickness(3,0,3,5);hero.BorderBrush=B(Night?"#955A88":"#FFFFFF");
            var top=new DockPanel();
            var art=RoomArt();DockPanel.SetDock(art,Dock.Right);top.Children.Add(art);
            var words=new StackPanel{VerticalAlignment=VerticalAlignment.Center,Margin=new Thickness(6,0,0,0)};
            var heading=RoomText(new[]{"Your library","Before you play","Stellar shortcuts","Gear check"}[roomPage],21,true);
            words.Children.Add(heading);
            words.Children.Add(RoomText(new[]{"Choose a card to see launch options.","Check your shortcuts or open Windows controls.","These keys work inside Stellar.","Windows defaults. Games and VR can use other devices."}[roomPage]));
            top.Children.Add(words);hero.Child=top;body.Children.Add(hero);
            var tabs=new WrapPanel();
            string[] titles={"Library","Before play","Shortcuts","Gear check"};
            for(int i=0;i<titles.Length;i++){
                int page=i;
                var button=Btn("Room "+titles[i],titles[i],()=>{
                    if(page==3){ShowGear();return;}
                    roomPage=page;Fill(GameRoom);
                },roomPage==i);
                if(page==3){button.ToolTip=Hint("Check desktop devices and space   Ctrl+Shift+G");button.IsEnabled=!quiet;button.Opacity=quiet?.55:1;}
                tabs.Children.Add(button);
            }
            body.Children.Add(tabs);
            if(roomPage==2){RoomHelp(body);return;}
            if(roomPage==3){gear=new GearView(this,body,requestedGear);return;}
            var spaces=new WrapPanel {Margin=new Thickness(0,3,0,4)};
            Action<string,string> filter=(id,label)=>{
                var b=Btn("Shelf "+id,label,()=>{roomSpace=id;Fill(GameRoom);},roomSpace==id);
                b.Padding=new Thickness(8,4,8,4);spaces.Children.Add(b);
            };
            filter("|","\u2665  Favorites  "+prefs.Favorites.Count);
            foreach(var space in store.Spaces)filter(space.Name,space.Name);
            body.Children.Add(spaces);
            if(roomPage==1){BeforePlay(body);return;}
            Library(body);
        }

        class ShelfItem {
            public Space Space;
            public DeskItem App;
            public string Id {get{return Space.Name+"|"+App.Label;}}
        }
        ShelfItem[] Shelf(){
            var all=store.Spaces.SelectMany(s=>s.Apps.Select(a=>new ShelfItem{Space=s,App=a}));
            return roomSpace=="|"?all.Where(x=>prefs.Favorites.Contains(x.Id)).OrderBy(x=>prefs.Favorites.IndexOf(x.Id)).ToArray():
                all.Where(x=>x.Space.Name==roomSpace).ToArray();
        }
        void Library(Panel body){
            Settings catalog=null;
            try {catalog=ReadLauncher();}
            catch {body.Children.Add(RoomText("Check the local launcher file. Cards are available for preview."));}
            var entries=Shelf();
            var tiles=new UniformGrid {Columns=2};
            tiles.SizeChanged+=delegate {tiles.Columns=tiles.ActualWidth>=820?3:tiles.ActualWidth>=482?2:1;};
            body.Children.Add(tiles);
            foreach(var entry in entries) {
                bool liked=prefs.Favorites.Contains(entry.Id);
                var card=Box(Night?"#E032253F":"#F5FFFFFF",15,2);
                card.Margin=new Thickness(3);
                card.BorderBrush=B(liked?Accent:Night?"#654863":"#F3CBDF");
                var pair=new DockPanel();
                var heart=Glyph(liked?"\uEB52":"\uEB51",17);
                heart.Foreground=B(liked?(Night?"#FF99C6":"#B41957"):ink);
                var change=Btn("Favorite "+entry.Id,heart,()=>{
                    if(!prefs.Favorites.Remove(entry.Id))prefs.Favorites.Add(entry.Id);
                    Fill(GameRoom);
                });
                change.Background=Brushes.Transparent;
                change.ToolTip=Hint(liked?"Remove from favorites":"Add to favorites");
                change.Padding=new Thickness(6);DockPanel.SetDock(change,Dock.Right);pair.Children.Add(change);
                var content=new DockPanel();
                var badge=Badge(entry.App,36,entry.Space);badge.VerticalAlignment=VerticalAlignment.Center;
                badge.Margin=new Thickness(0,0,7,0);content.Children.Add(badge);
                var names=new StackPanel {VerticalAlignment=VerticalAlignment.Center};
                var title=Text(entry.App.Label,14,true);
                title.TextWrapping=TextWrapping.Wrap;title.MaxHeight=40;
                names.Children.Add(title);
                var tile=MatchLaunch(catalog,entry.Space.Name,entry.App.Label);
                string type=tile==null?(entry.App.Label=="Documents"?"Folders":"Preview"):
                    tile.Target.StartsWith("steam://")?"Steam":tile.Target.EndsWith(".lnk",StringComparison.OrdinalIgnoreCase)?"Shortcut":"App";
                var kind=Text(roomSpace=="|"?entry.Space.Name+"   \u00b7   "+type:type,12);
                kind.Margin=new Thickness(0,3,0,0);kind.Opacity=.85;names.Children.Add(kind);
                content.Children.Add(names);
                var open=Btn("Shelf card "+entry.Id,content,()=>{
                    if(active!=entry.Space)Choose(entry.Space);
                    Preview(entry.App);
                });
                open.ToolTip=Hint(entry.Space.Name+"   /   "+entry.App.Label);
                open.HorizontalContentAlignment=HorizontalAlignment.Stretch;open.Background=Brushes.Transparent;
                open.Padding=new Thickness(6);open.MinHeight=53;
                pair.Children.Add(open);card.Child=pair;tiles.Children.Add(card);
            }
            if(entries.Length==0)body.Children.Add(RoomText("Choose a space and select the heart on a card to keep it here."));
            var bottom=new WrapPanel();
            var save=Btn("Save favorites","Save layout",()=>Persist(false));
            save.ToolTip=Hint("Remember favorites and current desktop changes");
            bottom.Children.Add(save);
            bottom.Children.Add(Btn("Room tasks","Task Manager",()=>Open(Tasks)));
            bottom.Children.Add(Btn("Room quiet",quiet?"Resume Stellar":"Quiet mode",ToggleQuiet,quiet));
            body.Children.Add(bottom);
        }
        void RoomReadings(){
            if(roomStatus==null)return;
            roomStatus.Text=readings.At==default(DateTime)?"No reading yet":
                readings.Network+"   \u00b7   Battery "+readings.Power+"   \u00b7   "+readings.Supply+"\n"+
                (quiet?"Paused   \u00b7   ":"")+"Checked "+readings.At.ToString("t");
        }
        void BeforePlay(Panel body) {
            var strip=Box(Wash,13,7);strip.Margin=new Thickness(3,4,3,4);
            strip.BorderThickness=new Thickness(0);
            var statusLine=new DockPanel();
            var read=Btn("Room refresh","Refresh",ReadStatus);DockPanel.SetDock(read,Dock.Right);statusLine.Children.Add(read);
            roomStatus=RoomText("",13,true);statusLine.Children.Add(roomStatus);strip.Child=statusLine;
            body.Children.Add(strip);RoomReadings();
            var tools=new UniformGrid {Columns=3};
            tools.SizeChanged+=delegate {tools.Columns=tools.ActualWidth>=443?3:2;};
            foreach(string name in new[]{"Sound","Volume mixer","Game Mode","Graphics","Display","Network"})tools.Children.Add(NativeButton(name));
            body.Children.Add(tools);
            var report=new StackPanel();
            body.Children.Add(Btn("Check links","Check shortcuts",()=>CheckShelf(report),true));
            body.Children.Add(RoomText("Checks local file presence only. A shortcut can still point to a missing app. Nothing is launched.",12));
            body.Children.Add(report);
        }
        void CheckShelf(Panel report){
            report.Children.Clear();
            Settings catalog;
            try {catalog=ReadLauncher();}
            catch {report.Children.Add(RoomText("Could not read the launcher file. Review the local copy."));return;}
            var entries=Shelf();
            if(entries.Length==0)report.Children.Add(RoomText("No cards in this group yet."));
            foreach(var entry in entries){
                var tile=MatchLaunch(catalog,entry.Space.Name,entry.App.Label);
                string state="No manual app route";
                if(tile!=null){
                    if(tile.Target.StartsWith("steam://")||tile.Target.StartsWith("shell:"))state="App link, unverified";
                    else {
                        try {Session.CheckTile(tile);state=tile.Target.EndsWith(".lnk",StringComparison.OrdinalIgnoreCase)?"Shortcut file found":"App file found";}
                        catch {state="File unavailable";}
                    }
                }
                var line=RoomText(entry.Space.Name+" / "+entry.App.Label+"   \u00b7   "+state,13,true);
                line.Tag="Checked "+entry.Id;report.Children.Add(line);
            }
        }
        void RoomHelp(Panel body) {
            var shortcuts=new[]{
                new[]{"Ctrl+G","Game Room"},new[]{"Ctrl+F","Find an app in any space"},new[]{"Ctrl+Space","Start"},
                new[]{"Ctrl+T","Task Manager"},new[]{"Ctrl+I","Settings and interface size"},new[]{"Ctrl+E","Explorer"},
                new[]{"Ctrl+Shift+T","Open or refresh temperatures"},
                new[]{"Ctrl+Shift+G","Check audio, display and available space"},
                new[]{"Ctrl+K","Calendar"},new[]{"Ctrl+Shift+Q","Pause or resume Stellar"},new[]{"Ctrl+Shift+M","Reduce motion"},
                new[]{"Ctrl+Shift+H","Hide or show menu pictures"},new[]{"Ctrl+Tab","Switch windows. Add Shift to go back."},
                new[]{"Ctrl+Shift+\u2190 / \u2192","Snap left or right"},new[]{"Ctrl+Shift+\u2191 / \u2193","Maximize or restore"},
                new[]{"Ctrl+plus / minus","Zoom in or out. Ctrl+0 resets."},new[]{"F5","Refresh the shortcut catalog"},new[]{"F1","This guide"}};
            foreach(var pair in shortcuts){
                var row=new DockPanel {Margin=new Thickness(2,3,2,0)};
                var key=Box(Wash,10,3);key.BorderThickness=new Thickness(0);key.Width=142;
                key.Child=RoomText(pair[0],13,true);row.Children.Add(key);row.Children.Add(RoomText(pair[1],13));
                body.Children.Add(row);
            }
        }
    }
}
