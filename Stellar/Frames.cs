using System;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Media.Imaging;

namespace Stellar {
    // Reusable transparent motifs. Bake the curves and highlights once per style.
    internal sealed class Garland {
        static readonly Garland[] styles=new Garland[4];
        internal static Garland Get(bool night,bool raised) {
            int i=(night?2:0)+(raised?1:0);
            return styles[i] ?? (styles[i]=new Garland(night,raised));
        }
        internal readonly BitmapSource blossom,ivory,bud,bow,heart,vine,glint;
        readonly bool night,raised;
        readonly Brush gold,pearl,lace,rose;
        static Brush B(string color){return Landscape.B(color);}
        static Color C(string value){return Landscape.B(value).Color;}
        static LinearGradientBrush Stripe(double angle,params string[] colors) {
            var brush=new LinearGradientBrush { StartPoint=new Point(.5-.5*Math.Cos(angle),.5-.5*Math.Sin(angle)),
                EndPoint=new Point(.5+.5*Math.Cos(angle),.5+.5*Math.Sin(angle)) };
            for(int i=0;i<colors.Length;i++)brush.GradientStops.Add(new GradientStop(C(colors[i]),(double)i/(colors.Length-1)));
            return brush;
        }
        static void Shape(DrawingContext d,string path,Brush fill,Brush line=null,double width=1){
            Pen pen=line==null?null:new Pen(line,width){StartLineCap=PenLineCap.Round,EndLineCap=PenLineCap.Round,LineJoin=PenLineJoin.Round};
            d.DrawGeometry(fill,pen,Geometry.Parse(path));
        }
        static void Dot(DrawingContext d,double x,double y,double r,Brush brush){
            d.DrawEllipse(brush,null,new Point(x,y),r,r);
        }
        static BitmapSource Bake(Action<DrawingContext> draw) {
            var visual=new DrawingVisual();
            using(var d=visual.RenderOpen()){
                d.PushTransform(new TranslateTransform(64,64));
                draw(d);
                d.Pop();
            }
            var bitmap=new RenderTargetBitmap(256,256,192,192,PixelFormats.Pbgra32);
            bitmap.Render(visual);bitmap.Freeze();return bitmap;
        }
        Garland(bool dark,bool depth) {
            night=dark;raised=depth;
            gold=raised? (Brush)Stripe(1.34,"#A94E47","#FFDEA1","#FFF6C6","#EB9A77","#FFF6D5","#C95E61"):B("#E8A47D");
            lace=B(night?"#FFD2EB":"#FFFDFF");
            pearl=raised?(Brush)new RadialGradientBrush(C("#FFFEFE"),C("#EA89B2")){GradientOrigin=new Point(.28,.2)}:lace;
            rose=B(night?"#CC528E":"#F475AD");
            blossom=Bake(d=>Flower(d,false));
            ivory=Bake(d=>Flower(d,true));
            bow=Bake(Ribbon);heart=Bake(Gem);vine=Bake(Tendril);
            bud=Bake(d=>{
                Shade(d,22,39);
                Shape(d,"M0,38 C-9,22 -34,-4 -16,-29 Q-8,-40 0,-34 Q13,-44 20,-24 C32,-2 10,27 0,38Z",
                    raised?(Brush)Stripe(.5,"#F982B2","#FFF4FC","#F778BB"):rose,lace,2);
                Shape(d,"M0,36 Q-20,0 -5,-19 Q-13,4 0,36",lace);
            });
            glint=Bake(d=>Shape(d,"M0,-45 Q4,-3 34,0 Q4,4 0,45 Q-3,5 -34,0 Q-3,-4 0,-45",lace));
        }
        void Shade(DrawingContext d,double w,double h) {
            if(!raised)return;
            var blur=new RadialGradientBrush(C(night?"#EC060117":"#B56D214F"),C("#0061163A"));
            blur.GradientStops.Add(new GradientStop(C(night?"#7F0B0018":"#626B1C46"),.60));
            d.DrawEllipse(blur,null,new Point(1,6),w*1.32,h*1.32);
        }
        void Flower(DrawingContext d,bool light) {
            Shade(d,41,41);
            Brush fill=light?B(night?"#EAA9D6":"#FFE8F4"):rose;
            if(raised)fill=light?Stripe(1.56,night?"#FFE0F9":"#FFFFFF","#FFD6EF","#FF86B9"):
                Stripe(1.56,night?"#FFC4EA":"#FFF4FE",night?"#E982BD":"#FFA0D3",night?"#A73479":"#ED4D9A");
            const string petal="M0,2 C-10,-3 -25,-24 -13,-37 Q-5,-45 0,-38 Q7,-45 14,-36 C24,-22 11,-4 0,2Z";
            for(int i=0;i<5;i++) {
                d.PushTransform(new RotateTransform(i*72));
                Shape(d,petal,fill,B("#B4D84787"),2.6);
                Shape(d,petal,null,lace,1.45);
                if(raised) {
                    Shape(d,"M-14,-22 Q-17,-34 -6,-37 Q-13,-32 -14,-22 M-1,-8 Q-3,-19 -9,-26 Q-3,-21 -1,-8 M2,-9 Q10,-15 13,-29 Q12,-14 2,-9",B("#BCFFFFFF"));
                    Dot(d,9,-32,1.45,lace);
                }
                d.Pop();
            }
            for(int i=0;i<10;i++){
                d.PushTransform(new RotateTransform(36*i));
                double n=i%2==0?13:10;
                d.DrawLine(new Pen(lace,.85),new Point(0,0),new Point(.6,-n));
                Dot(d,.6,-n,1.68,B("#FFEDB4"));d.Pop();
            }
            Dot(d,0,0,7,gold);Dot(d,0,0,4.9,B("#FFCC76"));Dot(d,-1.6,-2,2.2,lace);
        }
        void Gem(DrawingContext d){
            const string shape="M0,-16 C-19,-38 -47,-11 -22,11 L0,30 L22,11 C47,-11 19,-38 0,-16 Z";
            Shade(d,30,26);
            Shape(d,shape,gold,B("#974866"),2);
            Shape(d,shape,null,lace,1.2);
            d.PushTransform(new ScaleTransform(.78,.78));
            Shape(d,shape,raised?(Brush)Stripe(1.55,"#DD206F","#FF86CB","#FEDEF8","#FF56A4"):rose,lace,2.8);
            Shape(d,"M-23,-6 Q-21,-19 -10,-14 Q-16,-13 -23,-6 M-9,12 L0,24 L12,10 L0,16Z",lace);
            d.Pop();
        }
        void Ribbon(DrawingContext d) {
            Shade(d,46,24);
            for(int i=0;i<2;i++) {
                d.PushTransform(new ScaleTransform(i==0?1:-1,1));
                var satin=raised?(Brush)Stripe(.26,"#A42364","#FF82CB","#FFF4FF","#FF91D1","#D63D8B","#FFA8DD"):rose;
                Shape(d,"M3,0 Q24,5 44,29 L30,27 L25,42 Q21,24 3,10 Z",satin,lace,1.7);
                Shape(d,"M5,0 C24,-14 46,-36 48,-13 Q52,7 45,12 Q35,18 5,5Z",satin,lace,1.65);
                Shape(d,"M7,4 C22,0 37,-2 46,8 Q39,18 7,4Z",B("#C33075"),lace,1.1);
                if(raised)Shape(d,"M9,0 Q25,-8 43,-9 Q29,-5 9,0 M14,13 Q24,21 27,30 Q18,19 14,13",B("#E4FFFFFF"));
                d.Pop();
            }
            d.PushTransform(new ScaleTransform(.49,.49));Gem(d);d.Pop();
        }
        void Tendril(DrawingContext d) {
            const string stem="M-62,0 C-24,-2 -11,-27 18,-9 S46,8 62,0 M-39,-5 C-18,-10 -6,18 9,9 C15,5 11,-2 7,3 M14,-10 C31,5 38,-20 46,-9 Q50,-1 43,-5";
            if(raised){
                d.PushTransform(new TranslateTransform(.5,2.2));Shape(d,stem,null,B("#675E163F"),4);d.Pop();
            }
            Shape(d,stem,null,B(night?"#AC5880":"#DD9685"),3.1);
            Shape(d,stem,null,gold,2.4);
            if(raised)Shape(d,stem,null,B("#CFFFEED7"),.75);
            foreach(double x in new[]{-51,-43,3,19,34,51})Dot(d,x,x<0?-2:4,2.4,pearl);
        }
        internal static void Stamp(DrawingContext d,BitmapSource src,double x,double y,double size,double rotation=0) {
            d.PushTransform(new TranslateTransform(x,y));
            if(rotation!=0)d.PushTransform(new RotateTransform(rotation));
            d.DrawImage(src,new Rect(-size/2,-size/2,size,size));
            if(rotation!=0)d.Pop();
            d.Pop();
        }
    }

    // Layout rounding can otherwise cut off the trim at fractional DPI.
    // The content has its own ScrollViewer, and the desktop clips moving windows.
    internal sealed class WindowFrame : Border {
        protected override Geometry GetLayoutClip(Size slot) { return null; }
    }
    internal sealed class FloralTrim : FrameworkElement {
        readonly Garland art;
        readonly bool bar,night,raised,black;
        internal FloralTrim(bool night,bool raised,bool black,bool taskbar) {
            IsHitTestVisible=false;
            RenderOptions.SetBitmapScalingMode(this,BitmapScalingMode.HighQuality);
            this.bar=taskbar;this.night=night;this.raised=raised;this.black=black;
            art=Garland.Get(night,raised);
        }
        static void Mark(DrawingContext d,BitmapSource image,double x,double y,double size,double rotation=0) {
            Garland.Stamp(d,image,x,y,size,rotation);
        }
        void Edge(DrawingContext d,double x,double y,double length,double angle,bool side) {
            d.PushTransform(new TranslateTransform(x,y));d.PushTransform(new RotateTransform(angle));
            int n=Math.Max(1,(int)Math.Round((length-52)/(side?123:140)));
            double segment=(length-52)/n;
            for(int i=0;i<n;i++) {
                double at=26+segment*(i+.5);
                Mark(d,art.vine,at,0,Math.Min(segment*1.05,148));
                Mark(d,art.bud,at-14,-12,23,-39);
                Mark(d,art.bud,at+17,-8,16,48);
                Mark(d,i%3==0?art.ivory:art.blossom,at,-3,(side?52:45)+(i%3==1?9:0),i*39-14);
                Mark(d,art.glint,at+24,-12,12);
                if(i>0){
                    Mark(d,art.bud,at-segment/2-10,-6,22,-58);
                    Mark(d,art.blossom,at-segment/2,0,i%2==0?29:36,15+i*45);
                }
            }
            d.Pop();d.Pop();
        }
        protected override void OnRender(DrawingContext d) {
            double w=ActualWidth,h=ActualHeight;
            if(w<150||h<36)return;
            var outside=Landscape.B(black?"#08060C":night?"#93527C":"#DB7FAA");
            var line=Landscape.B(black?"#29202F":night?"#ED9EC8":"#FFFFEA");
            d.DrawRoundedRectangle(null,new Pen(outside,4),new Rect(1,1,w-2,h-2),20,20);
            d.DrawRoundedRectangle(null,new Pen(line,1.25),new Rect(2,2,w-4,h-4),19,19);
            if(raised)d.DrawRoundedRectangle(null,new Pen(Landscape.B(black?"#070508":night?"#4D2D4F":"#F3B5C8"),1.5),
                new Rect(5,5,w-10,h-10),16,16);
            if(bar) {
                for(int i=0;i<2;i++) {
                    d.PushTransform(new TranslateTransform(i==0?0:w,h));
                    d.PushTransform(new ScaleTransform(i==0?1:-1,1));
                    Mark(d,art.vine,72,-3,123,2);
                    Mark(d,art.bud,40,-14,31,52);
                    Mark(d,art.blossom,58,-6,42,17);
                    Mark(d,art.ivory,83,-1,28,-9);
                    Mark(d,art.bud,113,-4,26,48);
                    Mark(d,art.glint,99,-14,14);
                    Mark(d,art.bud,2,-35,29,-32);
                    Mark(d,art.ivory,12,-10,72,-7);
                    Mark(d,art.blossom,0,-39,40,18);
                    Mark(d,art.glint,28,-28,20);
                    d.Pop();d.Pop();
                }
                return;
            }
            Edge(d,0,1,w,0,false);Edge(d,w-1,0,h,90,true);
            Edge(d,w,h-1,w,180,false);Edge(d,1,h,h,-90,true);
            for(int i=0;i<2;i++) {
                double end=i==0?0:w, dir=i==0?1:-1;
                Mark(d,art.bud,end-dir*9,36,40,-dir*37);
                Mark(d,art.blossom,end+dir*4,46,52,dir*15);
                Mark(d,art.ivory,end+dir*44,0,44,dir*24);
                Mark(d,art.bow,end+dir*2,10,102,dir*38);
                Mark(d,art.ivory,end+dir*18,-3,90,dir*28);
                Mark(d,art.glint,end-dir*7,-20,24);
                Mark(d,art.vine,end+dir*12,h-22,99,dir*70);
                Mark(d,art.bud,end-dir*9,h-29,39,-dir*43);
                Mark(d,art.ivory,end+dir,h-40,53,dir*14);
                Mark(d,art.bud,end+dir*44,h+8,39,dir*58);
                Mark(d,art.ivory,end+dir*45,h-2,64,dir*18);
                Mark(d,art.blossom,end+dir*12,h-7,100,dir*9);
                Mark(d,art.glint,end-dir*11,h-20,19);
            }
            double mid=w*.5;
            for(int i=-1;i<=1;i+=2) {
                Mark(d,art.vine,mid+i*56,-1,135,i>0?180:0);
                Mark(d,art.blossom,mid+i*47,0,50,i*15);
                Mark(d,art.ivory,mid+i*74,h,47,i*30);
                Mark(d,art.glint,mid+i*34,-18,16);
            }
            if(raised && w>600) {
                var pearl=Landscape.B("#FFF6EE");
                var rose=Landscape.B("#D983A6");
                for(int i=0;i<=16;i++) {
                    double t=i/16.0;
                    var point=new Point(mid-76+58*t,2+20*4*t*(1-t));
                    d.DrawEllipse(pearl,new Pen(rose,.65),point,1.9,1.9);
                }
                Mark(d,art.glint,mid-44,22,17);
            }
            Mark(d,art.blossom,mid,-9,77,-3);
            Mark(d,art.heart,mid,10,54);
            Mark(d,art.bow,mid,h-4,116);
        }
    }

    public sealed partial class Workspace {
        bool Night {get{return prefs.Night;}}
        bool Depth {get{return prefs.Flowers && prefs.Raised;}}
        string ink {get{return Night?"#F8EAF7":"#473751";}}
        string Surface {get{return Night?"#261D32":"#FFF9FE";}}
        string Selection {get{return Night?"#773D64":"#FFDEE9";}}
        string Frost {get{return Night?"#EA2A2037":"#EFFFFFFF";}}
        string Accent {get{return Night?new[]{"#FF8DBC","#70E1CA","#C8ACFF"}[prefs.Theme]:accents[prefs.Theme];}}
        string Wash {get{return Night?new[]{"#46263F","#173E40","#373055"}[prefs.Theme]:washes[prefs.Theme];}}
        bool previewStart;
        public void PreviewFrame(bool night) {
            prefs.Night=night;prefs.Flowers=true;prefs.Raised=true;
            prefs.BlackBorders=night;prefs.Borders.Clear();
            previewStart=true;
            Redraw();
        }
        FrameworkElementFactory Bubble(FrameworkElementFactory child) {
            var outer=new FrameworkElementFactory(typeof(Border));
            outer.SetValue(Border.BackgroundProperty,B(Surface));
            outer.SetValue(Border.BorderBrushProperty,B(Night?"#845B82":"#F2BAD3"));
            outer.SetValue(Border.BorderThicknessProperty,new Thickness(1));
            outer.SetValue(Border.PaddingProperty,new Thickness(6));
            outer.SetValue(Border.CornerRadiusProperty,new CornerRadius(13));
            outer.AppendChild(child);
            return outer;
        }
        ToolTip Hint(string title) {
            var line=Row();
            line.Children.Add(Landscape.Flower(16,Accent));
            line.Children.Add(Text("  "+title+" ",12,true));
            return new ToolTip {Content=line,HasDropShadow=false,
                Template=new ControlTemplate(typeof(ToolTip)){VisualTree=Bubble(new FrameworkElementFactory(typeof(ContentPresenter)))}};
        }
        Separator Divider() {
            var line=new FrameworkElementFactory(typeof(Border));
            line.SetValue(Border.BackgroundProperty,new LinearGradientBrush(B(Wash).Color,B(Accent).Color,0));
            line.SetValue(HeightProperty,1.0);
            line.SetValue(MarginProperty,new Thickness(9,4,9,4));
            return new Separator {Template=new ControlTemplate(typeof(Separator)){VisualTree=line}};
        }
        ContextMenu PopupMenu() {
            var menu=new ContextMenu { Background=B(Surface),Foreground=B(ink),BorderBrush=B(Wash),
                FontFamily=FontFamily,FontSize=14, Padding=new Thickness(5), MinWidth=226 };
            var scroll=new FrameworkElementFactory(typeof(ScrollViewer));
            scroll.SetValue(ScrollViewer.VerticalScrollBarVisibilityProperty,ScrollBarVisibility.Auto);
            scroll.SetValue(ScrollViewer.HorizontalScrollBarVisibilityProperty,ScrollBarVisibility.Disabled);
            scroll.AppendChild(new FrameworkElementFactory(typeof(ItemsPresenter)));
            menu.Template=new ControlTemplate(typeof(ContextMenu)){VisualTree=Bubble(scroll)};
            ScrollColors(menu.Resources);
            return menu;
        }
        void Entry(ContextMenu menu,string title,Action action,bool on,MenuItem parent=null) {
            var item=new MenuItem { Header=title,IsChecked=on,Foreground=B(ink),Background=parent==null?Brushes.Transparent:B(Surface) };
            var row=new FrameworkElementFactory(typeof(Border));
            row.SetValue(Border.BackgroundProperty,new TemplateBindingExtension(Control.BackgroundProperty));
            row.SetValue(Border.CornerRadiusProperty,new CornerRadius(8));
            row.SetValue(Border.PaddingProperty,new Thickness(8,5,12,5));
            var label=new FrameworkElementFactory(typeof(TextBlock));
            label.SetValue(TextBlock.TextProperty,(on?"\u2713  ":"     ")+title);
            label.SetValue(TextBlock.ForegroundProperty,B(ink));
            row.AppendChild(label);
            var template=new ControlTemplate(typeof(MenuItem)){VisualTree=row};
            var trigger=new Trigger {Property=MenuItem.IsHighlightedProperty,Value=true};
            trigger.Setters.Add(new Setter(Control.BackgroundProperty,B(Selection)));
            template.Triggers.Add(trigger);
            item.Template=template;
            item.Click+=delegate {menu.IsOpen=false;action();};
            if(parent==null)menu.Items.Add(item);else parent.Items.Add(item);
        }
        bool IsBlack(string key) {
            bool result;
            return prefs.Borders.TryGetValue(key,out result)?result:prefs.BlackBorders;
        }
        ContextMenu BorderMenu(string key) {
            var menu=PopupMenu();
            bool individual=prefs.Borders.ContainsKey(key);
            Entry(menu,"Match all borders",()=>{prefs.Borders.Remove(key);Redraw();},!individual);
            Entry(menu,"Black border",()=>{prefs.Borders[key]=true;Redraw();},individual&&IsBlack(key));
            Entry(menu,"Theme border",()=>{prefs.Borders[key]=false;Redraw();},individual&&!IsBlack(key));
            menu.Items.Add(Divider());
            Entry(menu,"Save layout",()=>Persist(false),false);
            return menu;
        }
        void Frame(Border frame,string key,UIElement content) {
            bool black=IsBlack(key), bar=key=="Taskbar", menu=key=="Start";
            frame.ContextMenu=BorderMenu(key);
            frame.Padding=new Thickness(0);
            frame.BorderThickness=new Thickness(0);
            frame.Background=B(black?"#000000":Night?"#382B46":"#FFF9FD");
            frame.Effect=null;
            if(Depth || !prefs.Flowers)Shadow(frame);
            var host=new Grid();
            var margin=new Thickness(bar?4:9);
            if(prefs.Flowers && !bar)margin=new Thickness(13,menu?18:12,13,13);
            if(prefs.Flowers && key==Tasks)margin=new Thickness(13,12,13,25);
            var panel=new Border {Child=content,Margin=margin,CornerRadius=new CornerRadius(14),
                Background=B(Surface),Padding=bar?new Thickness(prefs.Flowers?31:4,4,prefs.Flowers?34:4,4):new Thickness(0)};
            if(bar && Depth)panel.Background=new LinearGradientBrush(B(Night?"#392C48":"#FFFAFE").Color,B(Night?"#21172D":"#FFDEEF").Color,90);
            host.Children.Add(panel);
            if(prefs.Flowers)host.Children.Add(new FloralTrim(Night,Depth,black,bar));
            frame.Child=host;
        }
        void Appearance(Panel parent) {
            Section(parent,"Appearance");
            var line=new WrapPanel();
            Action<string,string,bool,Action> option=(tag,title,enabled,change)=>{
                var toggle=Btn(tag,(enabled?"\u2713  ":"")+title,()=>{change();Redraw();},enabled);
                toggle.Padding=new Thickness(8,4,8,4);
                line.Children.Add(toggle);
            };
            option("Dark","Dark mode",Night,()=>prefs.Night=!Night);
            option("Black","Black borders",prefs.BlackBorders,()=>{prefs.BlackBorders=!prefs.BlackBorders;prefs.Borders.Clear();});
            option("Flowers","Flowers",prefs.Flowers,()=>{prefs.Flowers=!prefs.Flowers;});
            option("Depth","Raised",Depth,()=>{
                if(Depth)prefs.Raised=false;
                else {prefs.Flowers=true;prefs.Raised=true;}
            });
            parent.Children.Add(line);
            var tip=Text("Right-click a frame or the taskbar to change just its border.",12);
            tip.Margin=new Thickness(4,1,0,3);tip.TextWrapping=TextWrapping.Wrap;
            parent.Children.Add(tip);
        }
    }
}
