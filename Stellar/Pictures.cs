using System;
using System.IO;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Collections.Generic;
using System.Linq;
using Microsoft.Win32;

namespace Stellar {
    public sealed partial class Workspace {
        const string Shared="All menus";
        readonly Dictionary<string,BitmapSource> images=new Dictionary<string,BitmapSource>(StringComparer.OrdinalIgnoreCase);

        BitmapSource Decode(string file) {
            if(String.IsNullOrWhiteSpace(file) || file.Length<4 || file[1]!=':' || file[2]!='\\' ||
                file.IndexOf(':',2)>=0 || new DriveInfo(file.Substring(0,3)).DriveType!=DriveType.Fixed)
                throw new IOException();
            string path=Path.GetFullPath(file);
            BitmapSource ready;
            if(images.TryGetValue(path,out ready))return ready;
            string part=Path.GetPathRoot(path);
            foreach(string name in path.Substring(part.Length).Split('\\')){
                part=Path.Combine(part,name);
                if((File.GetAttributes(part)&(FileAttributes.Offline|FileAttributes.ReparsePoint))!=0) throw new IOException();
            }
            using(var input=new FileStream(path,FileMode.Open,FileAccess.Read,FileShare.Read)){
                if(input.Length==0 || input.Length>128L*1024*1024)throw new IOException();
                var header=BitmapDecoder.Create(input,BitmapCreateOptions.DelayCreation|BitmapCreateOptions.IgnoreColorProfile,
                    BitmapCacheOption.None).Frames[0];
                int w=header.PixelWidth,h=header.PixelHeight;
                if(w<=0 || h<=0 || (long)w*h>120000000L)throw new IOException();
                input.Position=0;
                var pic=new BitmapImage();
                pic.BeginInit();
                pic.CacheOption=BitmapCacheOption.OnLoad;
                pic.CreateOptions=BitmapCreateOptions.IgnoreColorProfile;
                if(w>=h && w>1800)pic.DecodePixelWidth=1800;
                if(h>w && h>1800)pic.DecodePixelHeight=1800;
                pic.StreamSource=input;
                pic.EndInit();
                pic.Freeze();
                if(images.Count>=6) images.Clear();
                images[path]=pic;
                return pic;
            }
        }

        string PictureKey(string window) {
            if(window=="App")return "App|"+Key(preview.Label);
            if(window==Files && prefs.Pictures.ContainsKey("Explorer|"+currentFolder))return "Explorer|"+currentFolder;
            return window;
        }
        Backdrop PhotoStyle(string window) {
            Backdrop p;
            if(prefs.Pictures.TryGetValue(PictureKey(window),out p))return p;
            if(prefs.Pictures.TryGetValue(Shared,out p))return p;
            return null;
        }
        BitmapSource ImageFor(string window) {
            if(picturesHidden)return null;
            var p=PhotoStyle(window);
            if(p==null || String.IsNullOrEmpty(p.File))return null;
            try { return Decode(p.File); }
            catch { Notice("Picture unavailable. Choose another local image.");return null; }
        }
        public void PreviewPicture(string file) {
            if(!SetPicture(Shared,file))return;
            var shared=prefs.Pictures[Shared];
            prefs.Pictures.Clear();
            prefs.Pictures[Shared]=shared;
            Loaded+=delegate {if(!previewStart)Open(Files);};
        }
        internal bool SetPicture(string scope,string file) {
            try {
                images.Remove(file);
                var bitmap=Decode(file);
                prefs.Pictures[scope]=new Backdrop {File=file, Mode=bitmap.PixelWidth<=bitmap.PixelHeight?"Right":"Fill", Strength=100};
            } catch { Notice("Choose a readable local picture. Your previous selection is safe.");return false; }
            Redraw();return true;
        }
        void BrowsePicture(string scope) {
            var pick=new OpenFileDialog {Title="Choose a background", Multiselect=false,
                CheckFileExists=true, RestoreDirectory=true,
                Filter="Pictures|*.png;*.jpg;*.jpeg;*.bmp;*.gif;*.tif;*.tiff;*.webp;*.heic;*.jfif|All files|*.*"};
            if(pick.ShowDialog(this)==true) SetPicture(scope,pick.FileName);
        }
        void ChangeStyle(string key,Backdrop p,string mode,int strength) {
            prefs.Pictures[key]=new Backdrop {File=p.File,Mode=mode,Strength=strength}; Redraw();
        }

        Button PictureButton(string window,FrameworkElement titleBar) {
            Button b=null;
            var label=Row();
            var caption=Text("  Picture",13,true);
            label.Children.Add(Glyph("\uEB9F",15));label.Children.Add(caption);
            // Keep the picture command available while freeing room for the
            // title and drag target. Measure in WPF units after any zoom.
            titleBar.SizeChanged+=delegate {
                double threshold=window==StartPanel?300:window=="App"?462:378;
                caption.Visibility=titleBar.ActualWidth<threshold?Visibility.Collapsed:Visibility.Visible;
            };
            b=Btn("Picture "+window,label,()=>{
                var menu=PictureMenu(window);
                b.ContextMenu=menu;
                menu.PlacementTarget=b;
                menu.Placement=System.Windows.Controls.Primitives.PlacementMode.Bottom;
                menu.IsOpen=true;
            });
            b.ToolTip=Hint("Change this background");
            return b;
        }

        ContextMenu PictureMenu(string window) {
            var menu=PopupMenu();
            if(picturesHidden){
                Entry(menu,"Show pictures",TogglePictures,false);
                return menu;
            }
            menu.MaxHeight=Math.Max(150,Math.Min(SystemParameters.WorkArea.Height,ActualHeight)-24);
            string key=PictureKey(window);
            var p=PhotoStyle(window);
            Action<string,Action,bool> add=(title,action,on)=>Entry(menu,title,action,on);
            add("Choose image...",()=>BrowsePicture(key),false);
            if(window==Files) {
                string tab="Explorer|"+currentFolder;
                if(key!=tab) add("Only "+currentFolder+"...",()=>BrowsePicture(tab),false);
                if(p!=null && !String.IsNullOrEmpty(p.File))add("Use on all Explorer tabs",()=>{
                    foreach(var k in prefs.Pictures.Keys.Where(k=>k.StartsWith("Explorer|")).ToArray())prefs.Pictures.Remove(k);
                    prefs.Pictures[Files]=p;Redraw();
                },false);
                if(prefs.Pictures.ContainsKey(tab)) add("Use Explorer default",()=>{prefs.Pictures.Remove(tab);Redraw();},false);
            }
            if(p!=null && !String.IsNullOrEmpty(p.File)) {
                menu.Items.Add(Divider());
                foreach(string name in new[]{"Left","Right","Fill","Fit"}){
                    string value=name;
                    add(name=="Left"?"Portrait on left":name=="Right"?"Portrait on right":name,
                        ()=>ChangeStyle(key,p,value,p.Strength),p.Mode==name);
                }
                menu.Items.Add(Divider());
                foreach(int n in new[]{40,70,100}){
                    int value=n;
                    add("Image strength   "+n+"%",()=>ChangeStyle(key,p,p.Mode,value),p.Strength==value);
                }
                menu.Items.Add(Divider());
                add("Use on all menus",()=>{prefs.Pictures.Clear();prefs.Pictures[Shared]=p;Redraw();},false);
                add("Remove here",()=>{prefs.Pictures[key]=new Backdrop();Redraw();},false);
            }
            if(prefs.Pictures.ContainsKey(key))add("Use default",()=>{prefs.Pictures.Remove(key);Redraw();},false);
            if(prefs.Pictures.ContainsKey(Shared))add("Clear shared image",()=>{prefs.Pictures.Remove(Shared);Redraw();},false);
            menu.Items.Add(Divider());
            add("Save layout",()=>Persist(false),false);
            return menu;
        }

        static bool Portrait(Backdrop p) { return p!=null && (p.Mode=="Left" || p.Mode=="Right"); }
        FrameworkElement Decorate(string name,FrameworkElement body,BitmapSource bitmap) {
            if(bitmap==null)return body;
            var p=PhotoStyle(name);
            var layer=new Grid { ClipToBounds=true };
            bool portrait=Portrait(p);
            bool left=p.Mode=="Left";
            var photo=new ImageBrush(bitmap){
                Stretch=p.Mode=="Fill"?Stretch.UniformToFill:Stretch.Uniform,
                AlignmentY=p.Mode=="Fill"?AlignmentY.Top:AlignmentY.Center,
                AlignmentX=portrait?(left?AlignmentX.Left:AlignmentX.Right):AlignmentX.Center,
                Opacity=Math.Max(.1,Math.Min(1,p.Strength/100.0))*(Night?.69:1)
            };
            var paper=Box(Wash,15,0);
            var art=Box("#00FFFFFF",15,0);
            art.Background=photo;
            var haze=Box("#00FFFFFF",15,0);
            paper.BorderThickness=art.BorderThickness=haze.BorderThickness=new Thickness(0);
            if(portrait) {
                var shade=new LinearGradientBrush();
                shade.StartPoint=new Point(left?1:0,.5);shade.EndPoint=new Point(left?0:1,.5);
                shade.GradientStops.Add(new GradientStop(B(Night?"#FF20192D":"#FFFFFAFE").Color,0));
                shade.GradientStops.Add(new GradientStop(B(Night?"#FF31243D":"#FFF6EDF9").Color,.45));
                shade.GradientStops.Add(new GradientStop(B(Night?"#E12F1D39":"#E1F7EEFD").Color,.55));
                shade.GradientStops.Add(new GradientStop(B(Night?"#00271D35":"#00FBEFFF").Color,.71));
                haze.Background=shade;
                Action adjust=delegate {
                    if(layer.ActualWidth<=0)return;
                    double width=layer.ActualWidth;
                    double span=Math.Min(width,layer.ActualHeight*bitmap.Width/bitmap.Height);
                    // First allocate readable space for controls. Where a
                    // separate portrait is too narrow, keep the picture as a
                    // softly tinted background under the full-width controls.
                    double readable=name==GameRoom?602:name==Files||name==Tasks?550:name==StartPanel?340:435;
                    double available=Math.Min(width*.49,Math.Min(span,Math.Max(0,width-readable)));
                    double blend=Clamp((available-.29*span)/Math.Max(1,.36*span),0,1);
                    double space=Math.Floor(available*blend);
                    double edge=Math.Max(1-span/width,1-space/width-.036*blend);
                    shade.Opacity=.82+.18*blend;
                    shade.GradientStops[3].Color=B(blend<.4?(Night?"#F031243D":"#F0F6EDF9"):(Night?"#00271D35":"#00FBEFFF")).Color;
                    shade.GradientStops[1].Offset=edge;
                    shade.GradientStops[2].Offset=edge+(1-edge)*.10;
                    shade.GradientStops[3].Offset=edge+(1-edge)*.34;
                    body.Margin=new Thickness(left?space:0,0,left?0:space,0);
                };
                layer.SizeChanged+=delegate {adjust();};
            } else {
                haze.Background=B(Night?"#B21D122F":"#A2FFFAFF");
            }
            layer.Children.Insert(0,paper);layer.Children.Insert(1,art);layer.Children.Insert(2,haze);
            layer.Children.Add(body);
            return layer;
        }
    }
}
