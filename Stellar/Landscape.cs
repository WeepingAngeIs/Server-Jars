using System;
using System.Windows;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Windows.Controls;
using System.Windows.Shapes;
using System.Windows.Media.Animation;

namespace Stellar {
    internal static class Landscape {
        internal static SolidColorBrush B(string color) {
            var b=new SolidColorBrush((Color)ColorConverter.ConvertFromString(color));
            b.Freeze(); return b;
        }
        static LinearGradientBrush Fade(string a,string b) {
            return new LinearGradientBrush(B(a).Color,B(b).Color,90);
        }
        static void Oval(DrawingContext d,Brush fill,double x,double y,double rx,double ry) {
            d.DrawEllipse(fill,null,new Point(x,y),rx,ry);
        }
        static void Shape(DrawingContext d,Brush fill,string path,Pen pen=null) {
            d.DrawGeometry(fill,pen,Geometry.Parse(path));
        }
        static void Bloom(DrawingContext d,Brush petal,double x,double y,double r,double angle) {
            d.PushTransform(new RotateTransform(angle,x,y));
            for(int i=0;i<5;i++){
                d.PushTransform(new RotateTransform(72*i,x,y));
                Oval(d,petal,x,y-r*.55,r*.41,r*.52);
                d.Pop();
            }
            Oval(d,B("#FFE8A1"),x,y,r*.31,r*.31);
            d.Pop();
        }
        static Image Picture(DrawingGroup scene,double size) {
            scene.Freeze();
            return new Image { Source=new DrawingImage(scene), Width=size,Height=size,Stretch=Stretch.Uniform,
                IsHitTestVisible=false };
        }
        internal static Image Flower(double size,string color) {
            var g=new DrawingGroup();
            using(var d=g.Open()) Bloom(d,B(color),20,20,18,12);
            return Picture(g,size);
        }
        internal static Image Folder(double size,string color) {
            var g=new DrawingGroup();
            using(var d=g.Open()) {
                Shape(d,B(color),"M2,12 Q2,6 8,6 H25 L33,13 H56 Q62,13 62,19 V47 Q62,53 56,53 H8 Q2,53 2,47 Z");
                d.DrawRoundedRectangle(Brushes.White,null,new Rect(6,16,52,29),4,4);
                d.DrawRoundedRectangle(Fade("#FFE9AC","#FFBE80"),new Pen(B("#FFF4DB"),1.5),new Rect(1,21,62,33),6,6);
                Bloom(d,Brushes.White,45,36,11,-7);
                Oval(d,B(color),45,36,3.5,3.5);
            }
            return Picture(g,size);
        }

        static readonly Brush[] backgrounds=new Brush[3];
        static int style=-1;
        internal static Brush Sky(int theme,bool night,bool raised) {
            int current=(night?2:0)+(raised?1:0);
            if(current!=style){Array.Clear(backgrounds,0,3);style=current;}
            if(backgrounds[theme]!=null) return backgrounds[theme];
            var flowers=raised?Garland.Get(night,true):null;
            string[] high={"#9ACBF6","#ABDFD9","#A79BEA"};
            string[] low={"#FFD8E8","#FFEBD8","#F9CCE3"};
            string[] hills={"#D4BBEF","#9AD4C7","#B7ACED"};
            string[] edge={"#E8B1D6","#91C3C1","#BC97CF"};
            var g=new DrawingGroup();
            using(var d=g.Open()) {
                d.PushClip(new RectangleGeometry(new Rect(0,0,1280,800)));
                d.DrawRectangle(Fade(night?new[]{"#12112D","#101F2B","#171234"}[theme]:high[theme],
                    night?new[]{"#6E4471","#335666","#514481"}[theme]:low[theme]),null,new Rect(0,0,1280,800));
                var rng=new Random(31);
                for(int i=0;i<89;i++) {
                    double x=rng.Next(1280), y=rng.Next(510), s=1+rng.NextDouble()*2;
                    Oval(d,B("#B0FFFFFF"),x,y,s,s);
                    if(i%4==0) {
                        d.PushTransform(new TranslateTransform(x,y));
                        Shape(d,Brushes.White,"M0,-11 Q1,-1 8,0 Q1,1 0,11 Q-1,1 -8,0 Q-1,-1 0,-11");
                        d.Pop();
                    }
                }
                Oval(d,B(night?"#12EAD0FF":"#2AFFFFFF"),844,288,137,137);
                Oval(d,B(night?"#1FE4BCFF":"#48FFFFFF"),844,288,113,113);
                if(night)Shape(d,Fade("#FAE3FC","#BC8CCC"),"M892,207 A96,96 0 1,0 919,345 A82,82 0 0,1 892,207Z");
                else Oval(d,Fade("#FFFEED","#FFE5BB"),844,288,96,96);
                if(night)d.PushOpacity(.18);
                Shape(d,B("#82FFFFFF"),"M0,275 Q83,225 153,301 Q228,266 262,345 Q401,339 418,417 L0,470Z");
                Shape(d,B("#88FFFFFF"),"M587,414 Q627,353 700,366 Q736,318 793,347 Q868,326 894,394 Q942,335 1019,363 Q1090,244 1203,310 Q1259,266 1280,299 L1280,504 Z");
                Shape(d,Fade("#FFFFFA","#FFE9F1"),"M0,455 Q45,365 160,401 Q218,352 268,406 Q362,393 389,473 Q488,411 550,484 Q653,417 718,476 Q776,396 911,437 Q965,385 1052,415 Q1161,311 1280,390 L1280,800 H0Z");
                Shape(d,B(hills[theme]),"M0,526 Q165,467 392,558 T880,536 T1280,485 V800 H0Z");
                Shape(d,Fade("#FFF3F1",edge[theme]),"M0,561 Q215,645 540,566 T1280,563 V800 H0Z");
                Shape(d,Fade("#FFDFEB",edge[theme]),"M0,664 Q191,555 495,649 Q788,766 994,616 Q1135,528 1280,575 V800 H0Z");
                if(night)d.Pop();
                // A little cat peeking over the flower bank.
                var ink=B(night?"#E6B3D8":"#734E68");
                var line=new Pen(ink,4){ StartLineCap=PenLineCap.Round, EndLineCap=PenLineCap.Round };
                d.PushTransform(new TranslateTransform(961,491));
                Shape(d,B(night?"#382841":"#FFFAF6"),"M13,110 Q-9,81 10,47 L14,-9 Q17,-25 53,11 Q80,4 110,12 Q147,-25 151,-8 L155,46 Q175,91 142,113 Q83,150 13,110Z",line);
                Shape(d,B("#FFBAD0"),"M23,28 L24,1 L44,18Z M120,18 L141,1 L142,29Z");
                foreach(int x in new[]{52,111}) {
                    Oval(d,ink,x,66,6,9);
                    Oval(d,Brushes.White,x-2,63,2,2);
                }
                Oval(d,B("#FFC9D7"),32,81,14,7); Oval(d,B("#FFC9D7"),130,81,14,7);
                Shape(d,null,"M68,77 Q73,87 81,76 Q89,87 94,77",line);
                Shape(d,null,"M3,70 L-14,66 M3,84 L-14,87 M160,70 L176,66 M160,84 L176,87",line);
                if(raised)Garland.Stamp(d,flowers.blossom,126,21,66,7);
                else Bloom(d,B("#FA88B3"),126,21,19,7);
                d.Pop();
                Shape(d,Fade(night?"#583759":"#FBE7F5",night?"#251934":edge[theme]),"M0,671 Q219,599 465,700 Q713,763 927,618 Q1038,571 1159,617 Q1227,632 1280,595 V800 H0Z");
                foreach(int x in new[]{997,1085}) {
                    d.DrawEllipse(B(night?"#382841":"#FFFAF6"),new Pen(ink,3),new Point(x,603),18,12);
                }
                for(int i=0;i<69;i++) {
                    double x=rng.Next(1300),y=rng.Next(672,803);
                    if(raised)Garland.Stamp(d,i%3==0?flowers.ivory:flowers.blossom,x,y+23,rng.Next(20,61),i*31);
                    else Bloom(d,B(i%3==0?"#FF99BA":i%3==1?"#FFF9FC":"#F8CCE5"),x,y,rng.Next(5,17),i*31);
                }

                // Cherry canopy at both edges.
                Shape(d,null,"M1290,20 Q1140,125 838,24 M1188,68 Q1160,146 1010,156 M-10,28 Q114,115 302,16",
                    new Pen(B("#AE799D"),9));
                for(int i=0;i<114;i++){
                    bool left=i%3==0;
                    double dx=rng.Next(left?310:439);
                    double y=(left?(raised?57:77):132)*(1-dx/(left?310:439))+rng.Next(-99,63);
                    if(raised)Garland.Stamp(d,i%3==1||i%5==0?flowers.ivory:flowers.blossom,left?dx:1280-dx,y,rng.Next(54,137),i*29);
                    else Bloom(d,B(new[]{"#FFBDD9","#FFE0EC","#FF9FC2","#FFEDF6"}[i%4]),left?dx:1280-dx,y,rng.Next(12,40),i*29);
                }
                foreach(int x in new[]{1166,1111,1050}) {
                    double y=155-(x-1050)*.24;
                    if(raised)Garland.Stamp(d,flowers.ivory,x,y,84,x);
                    else Bloom(d,B("#FFE8F1"),x,y,22,x);
                }
                if(raised) {
                    foreach(var p in new[]{new Point(987,203),new Point(1085,233),new Point(1172,307),
                        new Point(1243,217),new Point(722,119),new Point(304,74),new Point(337,93)}) {
                        Garland.Stamp(d,flowers.bud,p.X,p.Y,24+p.Y%18,-63+p.Y%117);
                    }
                    foreach(var p in new[]{new Point(896,122),new Point(1103,339),new Point(1197,295),
                        new Point(774,531),new Point(1237,365),new Point(353,39),new Point(1080,165)}) {
                        Garland.Stamp(d,flowers.glint,p.X,p.Y,10+p.Y%21);
                    }
                }
                if(night)d.DrawRectangle(B("#3F130823"),null,new Rect(0,0,1280,800));
                d.Pop();
            }
            g.Freeze();
            // Rasterize the static scene once. Moving petals should not repaint hundreds of curves.
            var visual=new DrawingVisual();
            RenderOptions.SetBitmapScalingMode(visual,BitmapScalingMode.HighQuality);
            using(var dc=visual.RenderOpen()) dc.DrawDrawing(g);
            var frame=new RenderTargetBitmap(1280,800,96,96,PixelFormats.Pbgra32);
            frame.Render(visual);frame.Freeze();
            var brush=new ImageBrush(frame){Stretch=Stretch.Fill};
            brush.Freeze();
            return backgrounds[theme]=brush;
        }

        internal static void Petals(Canvas layer,bool play) {
            foreach(UIElement e in layer.Children) {
                var translation=(TranslateTransform)((TransformGroup)e.RenderTransform).Children[1];
                translation.BeginAnimation(TranslateTransform.YProperty,null);
                translation.BeginAnimation(TranslateTransform.XProperty,null);
            }
            layer.Children.Clear();
            if(!play || layer.ActualHeight<1) return;
            var r=new Random(42);
            bool software=RenderCapability.Tier==0;
            for(int i=0;i<(software?8:16);i++) {
                var group=new TransformGroup();
                group.Children.Add(new RotateTransform(i*51));
                var offset=new TranslateTransform();
                group.Children.Add(offset);
                var e=new Ellipse {Width=8+i%6,Height=5+i%4,Fill=B(i%2==0?"#FFDBE8":"#FFF8FA"),
                    Opacity=.82,RenderTransform=group};
                layer.Children.Add(e);
                double x=r.NextDouble()*layer.ActualWidth;
                var fall=new DoubleAnimation(-18,layer.ActualHeight+18,TimeSpan.FromSeconds(10+i%7)){
                    RepeatBehavior=RepeatBehavior.Forever, BeginTime=TimeSpan.FromSeconds(-i*2.37)};
                var sway=new DoubleAnimation(x-24,x+32,TimeSpan.FromSeconds(2+i%4)){
                    AutoReverse=true,RepeatBehavior=RepeatBehavior.Forever,
                    EasingFunction=new SineEase{EasingMode=EasingMode.EaseInOut}};
                Timeline.SetDesiredFrameRate(fall,software?10:16);
                Timeline.SetDesiredFrameRate(sway,software?10:16);
                offset.BeginAnimation(TranslateTransform.YProperty,fall);
                offset.BeginAnimation(TranslateTransform.XProperty,sway);
            }
        }
    }
}
