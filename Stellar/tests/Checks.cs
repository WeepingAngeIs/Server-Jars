using System;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
using System.Collections.Generic;
using System.Web.Script.Serialization;
using System.Windows.Forms;

namespace Stellar {
    public static class Checks {
        [DllImport("kernel32.dll",CharSet=CharSet.Unicode,SetLastError=true)]
        static extern bool CreateHardLink(string link,string original,IntPtr ignored);
        static int passed;
        static void Check(bool ok,string name) {
            if (!ok) throw new Exception("Failed: " + name);
            Console.WriteLine("PASS " + name);
            passed++;
        }
        static void Reject(Action run,string name) {
            try { run(); }
            catch (Exception) { Check(true,name); return; }
            throw new Exception("Expected rejection: "+name);
        }

        public static void Run(string root,string script) {
            string data=Path.Combine(root,"State"), desk=Path.Combine(root,"Desktop"),
                start=Path.Combine(root,"Startup"), docs=Path.Combine(root,"Documents");
            foreach(var folder in new[]{data,desk,start,docs}) Directory.CreateDirectory(folder);
            var s=new Session(script,data,desk,start,root);
            var settings=s.Read();
            using(var form=Desktop.Build(settings,settings.Profiles.First())) {
                var panels=form.Controls.OfType<FlowLayoutPanel>().ToArray();
                var tabs=panels.Single(x=>x.Dock==DockStyle.Top);
                var cards=panels.Single(x=>x.Dock==DockStyle.Fill);
                Check(tabs.Controls.Count==2 && cards.Controls.Count==3, "launcher layout");
                typeof(Button).GetMethod("OnClick",System.Reflection.BindingFlags.Instance |
                    System.Reflection.BindingFlags.NonPublic).Invoke(tabs.Controls[1],new object[]{EventArgs.Empty});
                Check(cards.Controls.Count==2, "profile selection");
            }
            string app=Path.Combine(root,"Fixture.exe");
            File.WriteAllText(app,"inert fixture, never launched");
            var tile=new Tile {Label="Fixture",Target=app,SignIn=true};
            settings.Profiles[0].Apps=new []{tile};
            string plain=Path.Combine(docs,"Sample.txt"), noise=Path.Combine(docs,"Noise.log");
            byte[] payload=Enumerable.Repeat((byte)65,4194304).ToArray();
            byte[] random=new byte[1048576];
            new Random(9).NextBytes(random);
            File.WriteAllBytes(plain,payload);
            File.WriteAllBytes(noise,random);
            string[] files={@"Documents\Sample.txt",@"Documents\Noise.log"};
            settings.Compress=files;
            string config=Path.Combine(data,"settings.json"), journal=Path.Combine(data,"rollback.json");
            string shortcut=Path.Combine(desk,"Stellar.lnk"), login=Path.Combine(start,"Stellar - Fixture.lnk");
            Action write=()=>File.WriteAllText(config,new JavaScriptSerializer().Serialize(settings));
            Action plan=()=>s.Run("Plan","Everyday");
            Action apply=()=>s.Run("Apply","Everyday");
            Action undo=()=>s.Run("Rollback",null);
            write();
            long before=Storage.Bytes(plain);
            Reject(()=>s.Run("Apply","Everyday",config),"preview cannot apply");
            s.Run("Plan","Everyday",config);
            Check(!File.Exists(journal),"custom preview");
            Session.CheckTile(new Tile { Label="Example", Target=@"shell:AppsFolder\Example_123!App" });
            Session.CheckTile(new Tile { Label="Example", Target="steam://rungameid/123" });
            Check(true,"manual app identifiers");
            Reject(()=>Session.CheckTile(new Tile { Label="Example", Target=@"shell:AppsFolder\Example_123!App /extra" }),
                "app identifier arguments");
            plan();
            Check(!File.Exists(journal) && !File.Exists(shortcut) && !File.Exists(login) &&
                Storage.Bytes(plain)==before,"dry run");
            Reject(()=>s.Run("Apply","missing"),"unknown profile");
            settings.Compress=new[]{@"Documents\..\Sample.txt"}; write();
            Reject(plan,"path traversal");
            settings.Compress=new[]{@"Documents\Sample.txt:stream.txt"}; write();
            Reject(plan,"alternate stream");
            settings.Compress=new[]{files[0],files[0]}; write();
            Reject(plan,"duplicate");
            settings.Compress=files;
            tile.Target="https://example.invalid"; write();
            Reject(plan,"untrusted scheme");
            tile.Target="@Startup"; write();
            Reject(plan,"automatic settings launch");
            tile.Target=app; write();
            string second=Path.Combine(root,"Other.txt");
            Check(CreateHardLink(second,plain,IntPtr.Zero),"fixture hard link");
            Reject(plan,"multiple links");
            File.Delete(second);
            File.WriteAllText(login,"original");
            Reject(apply,"startup conflict");
            Check(File.ReadAllText(login)=="original" && !File.Exists(shortcut),"no overwrite");
            File.Delete(login);
            using(var locked=File.Open(plain,FileMode.Open,FileAccess.Read,FileShare.Read)) {
                Reject(apply,"write denied mid-apply");
            }
            Check(!File.Exists(journal) && !File.Exists(login) && !File.Exists(shortcut),"automatic recovery");
            foreach(var line in s.Run("Apply","Everyday"))
                if (line.StartsWith("Net data")) Console.WriteLine(line);
            long after=Storage.Bytes(plain);
            Console.WriteLine("Compressible fixture: {0} -> {1} bytes",before,after);
            Check(after<before && File.ReadAllBytes(plain).SequenceEqual(payload),"compression and content");
            Check(!File.GetAttributes(noise).HasFlag(FileAttributes.Compressed) &&
                File.ReadAllBytes(noise).SequenceEqual(random),"no-gain reversion");
            Check(File.Exists(login) && File.Exists(shortcut) && File.Exists(journal),"opt-in shortcuts");
            Reject(apply,"duplicate apply");
            File.AppendAllText(login,"edited");
            File.Move(plain,second);
            File.WriteAllBytes(plain,random);
            File.Delete(config);
            Reject(undo,"external changes");
            Check(File.Exists(login) && !File.Exists(shortcut) && File.Exists(journal) &&
                File.ReadAllBytes(plain).SequenceEqual(random),"partial rollback and retention");
            File.Delete(login);
            File.Delete(plain);
            File.Move(second,plain);
            undo();
            Check(!File.Exists(journal) && Storage.Bytes(plain)==before &&
                File.ReadAllBytes(plain).SequenceEqual(payload) &&
                !File.GetAttributes(plain).HasFlag(FileAttributes.Compressed),"retry without config");
            undo();
            Check(!File.Exists(journal),"idempotent rollback");
            write();
            s.Run("Apply","Create");
            Check(!File.Exists(login) && File.Exists(shortcut),"manual profile");
            undo();
            Check(!File.Exists(shortcut) && !File.Exists(journal),"clean rollback");
            Console.WriteLine("Stellar: {0} checks passed",passed);
        }
    }
}
