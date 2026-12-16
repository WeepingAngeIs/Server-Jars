using System;
using System.IO;
using System.Linq;
using System.Reflection;
using System.Diagnostics;
using System.Collections.Generic;
using System.Security.Cryptography;
using System.Web.Script.Serialization;
using System.Windows.Forms;

namespace Stellar {
    public static class LocalChecks {
        static void Verify(bool condition, string issue) {
            if (!condition) throw new Exception("Local session: " + issue);
        }

        static string[] Snapshot(string root) {
            using(var hash=SHA256.Create()) {
                return Directory.GetFileSystemEntries(root,"*",SearchOption.AllDirectories)
                    .OrderBy(path=>path,StringComparer.Ordinal)
                    .Select(path=>path + "|" + File.GetAttributes(path) +
                        (Directory.Exists(path) ? "" : "|" + File.GetLastWriteTimeUtc(path).Ticks +
                        "|" + Convert.ToBase64String(hash.ComputeHash(File.ReadAllBytes(path)))))
                    .ToArray();
            }
        }

        static void Click(Control c) {
            typeof(Button).GetMethod("OnClick",BindingFlags.Instance | BindingFlags.NonPublic)
                .Invoke(c,new object[]{EventArgs.Empty});
        }

        static FlowLayoutPanel Panel(Form f,DockStyle dock) {
            return f.Controls.OfType<FlowLayoutPanel>().Single(x=>x.Dock==dock);
        }

        static void CheckSurface(Control parent) {
            foreach(Control c in parent.Controls) {
                Verify(c is Button || c is Label || c is FlowLayoutPanel,"unexpected input control");
                CheckSurface(c);
            }
        }

        public static void Run(string root,string script) {
            var clock=new Stopwatch();
            string[] paths={
                @"Client\Client.exe", @"Client\config\libraryfolders.vdf", @"Client\config\preferences.vdf",
                @"Client\userdata\Example\local\settings.vdf", @"Client\userdata\Example\remote\save.dat",
                @"LibraryOne\steamapps\appmanifest_101.acf", @"LibraryOne\steamapps\common\GameA\game.bin",
                @"LibraryTwo\steamapps\appmanifest_202.acf", @"LibraryTwo\steamapps\common\GameB\game.bin",
                @"LibraryTwo\steamapps\common\Shared\redistributable.bin",
                @"Documents\Saved Games\Example\save.json", @"LibraryOne\workshop\content\example.dat",
                @"Runtime\headset.settings", @"Editor\preferences.json", @"Remote\connection.settings",
                @"Desktop\Existing.lnk", @"Startup\Existing.lnk", @"State\settings.json",
                @"Game\Mods\Example\texture.bin", @"Game\Mods\Example\manifest.json",
                @"Tools\Loader\profile.ini", @"Tools\Loader\paths.json", @"Tools\Loader\Dependencies\shared.bin",
                @"Game\Dependencies\service.bin", @"Game\Protection\component.bin"
            };
            foreach (var path in paths) {
                string dest=Path.Combine(root,path);
                Directory.CreateDirectory(Path.GetDirectoryName(dest));
                File.WriteAllText(dest,"Synthetic content for "+path);
            }
            File.WriteAllText(Path.Combine(root,paths[1]),"LibraryOne\nLibraryTwo\n");
            File.WriteAllText(Path.Combine(root,paths[21]),@"{""location"":""Game/Mods/Example""}");
            File.WriteAllText(Path.Combine(root,paths[10]),new string('x',131072));
            var session=new Session(script,Path.Combine(root,"State"),Path.Combine(root,"Desktop"),
                Path.Combine(root,"Startup"),root);
            var client=new Tile { Label="Client", Target=Path.Combine(root,paths[0]), SignIn=true };
            var missing=new Tile { Label="Moved", Target=Path.Combine(root,"Uninstalled.exe") };
            var manual=new Tile { Label="Play", Target="steam://rungameid/101", CloseAfterLaunch=true };
            var profiles=new[]{
                new Profile { Name="Play", Color="#99EECC", Apps=new[]{client,manual} },
                new Profile { Name="Tools", Color="#ABCDE0", Apps=new[]{missing} }
            };
            // Deliberately include apply-only options. Opening a view must ignore them.
            var settings=new Settings { Desktop=true, Profiles=profiles, Compress=new[]{paths[10]} };
            string view=Path.Combine(root,"Local.json");
            File.WriteAllText(view,new JavaScriptSerializer().Serialize(settings));
            string[] before=Snapshot(root);
            var seen=new List<ProcessStartInfo>();
            bool inspected=false;
            Exception failure=null;
            using (var timer=new Timer { Interval=25 }) {
                timer.Tick += delegate {
                    if(Application.OpenForms.Count==0) return;
                    timer.Stop();
                    var f=Application.OpenForms[0];
                    try {
                        clock.Stop();
                        Verify(Application.OpenForms.Count==1 && f.Text=="Stellar","unexpected window");
                        CheckSurface(f);
                        Verify(Panel(f,DockStyle.Fill).Controls.Count==2,"app tiles were not the first screen");
                        inspected=true;
                    } catch(Exception error) { failure=error; }
                    finally { f.Close(); }
                };
                timer.Start();
                clock.Start();
                session.Run("Open",null,view);
            }
            if(failure!=null) throw failure;
            Verify(inspected && Application.OpenForms.Count==0,"launcher window lifecycle");
            Console.WriteLine("PASS existing session opened straight to tiles; one form, zero input controls; first UI timer {0} ms",clock.ElapsedMilliseconds);
            Verify(before.SequenceEqual(Snapshot(root)),"open changed fixtures");

            var read=session.Read(view,false);
            using(var window=Desktop.Build(read,read.Profiles[0],seen.Add)) {
                var tabs=Panel(window,DockStyle.Top);
                var cards=Panel(window,DockStyle.Fill);
                clock.Restart();
                for(int i=1;i<=100;i++) {
                    Click(tabs.Controls[i%2]);
                    CheckSurface(window);
                    Verify(cards.Controls.Count==(i%2==1 ? 1 : 2),"profile changed");
                }
                clock.Stop();
                Verify(seen.Count==0 && before.SequenceEqual(Snapshot(root)),"navigation side effects");
                Console.WriteLine("PASS 100 synthetic tab switches in {0} ms; zero launch requests",clock.ElapsedMilliseconds);
                Click(tabs.Controls[1]);
                Click(cards.Controls[0]);
                Verify(seen.Count==0 && !window.IsDisposed,"stale target blocked launcher");
                Click(tabs.Controls[0]);
                Click(cards.Controls[0]);
                Verify(!window.IsDisposed && seen.Count==1 && seen[0].FileName==client.Target,"manual launch");
                Click(cards.Controls[1]);
                Verify(window.IsDisposed && seen.Count==2 && seen[1].FileName==manual.Target,"close on handoff");
                Verify(seen.All(i=>i.UseShellExecute && String.IsNullOrEmpty(i.Arguments) &&
                    String.IsNullOrEmpty(i.Verb) && String.IsNullOrEmpty(i.UserName) &&
                    String.IsNullOrEmpty(i.Domain) && i.Password==null && !i.LoadUserProfile),
                    "identity or verb override");
            }
            using(var window=Desktop.Build(read,read.Profiles[0],i=>{throw new IOException();})) {
                Click(Panel(window,DockStyle.Fill).Controls[1]);
                Verify(!window.IsDisposed,"closed despite failed handoff");
            }
            Console.WriteLine("PASS two captured manual handoffs without credentials or elevation; missing and failed targets stay open");
            Verify(before.SequenceEqual(Snapshot(root)),"application, save, profile or mod fixture changed");
            Console.WriteLine("PASS {0} fixture files unchanged including two libraries, saves, user data, mods, loader paths and dependencies",paths.Length+1);
        }
    }
}
