using System;
using System.IO;
using System.Linq;
using System.Collections.Generic;
using System.Runtime.InteropServices;
using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;
using System.Web.Script.Serialization;

namespace Stellar {
    public class Tile {
        public string Label {get;set;}
        public string Target {get;set;}
        public bool SignIn {get;set;}
        public bool CloseAfterLaunch {get;set;}
    }
    public class Profile {
        public string Name {get;set;}
        public string Color {get;set;}
        public Tile[] Apps {get;set;}
    }
    public class Settings {
        public bool Desktop {get;set;}
        public Profile[] Profiles {get;set;}
        public string[] Compress {get;set;}
    }
    public class Change {
        public string Kind {get;set;}
        public string Name {get;set;}
        public string Identity {get;set;}
        public long Before {get;set;}
    }
    public class Session {
        readonly string script, state, desktop, startup, home, journal, config;
        readonly JavaScriptSerializer json = new JavaScriptSerializer();
        static readonly string[] Places = { "@Desktop", "@Documents", "@Pictures", "@Music", "@Startup" };

        public static Session ForUser(string script) {
            return new Session(script,
                Path.Combine(Folder(Environment.SpecialFolder.LocalApplicationData), "Stellar"),
                Folder(Environment.SpecialFolder.DesktopDirectory),
                Folder(Environment.SpecialFolder.Startup),
                Folder(Environment.SpecialFolder.UserProfile));
        }

        static string Folder(Environment.SpecialFolder folder) {
            return Environment.GetFolderPath(folder,Environment.SpecialFolderOption.DoNotVerify);
        }

        internal Session(string script, string state, string desktop, string startup, string home) {
            this.script = script;
            this.state = state;
            this.desktop = desktop;
            this.startup = startup;
            this.home = home;
            config = Path.Combine(state, "settings.json");
            journal = Path.Combine(state, "rollback.json");
        }

        static void Require(bool condition, string message) {
            if (!condition) throw new InvalidOperationException(message);
        }

        static void LocalSyntax(string path) {
            Require(!String.IsNullOrEmpty(path) && Regex.IsMatch(path, @"^[A-Za-z]:\\") &&
                path.IndexOf(':',2) < 0 && path.IndexOfAny(Path.GetInvalidPathChars()) < 0 &&
                !path.Split('\\').Any(part=>part == ".." || part == "." || part.EndsWith(" ") || part.EndsWith(".")),
                "Use a canonical local path.");
        }

        static void Local(string path) {
            LocalSyntax(path);
            Require(new DriveInfo(Path.GetPathRoot(path)).DriveType == DriveType.Fixed && path == Path.GetFullPath(path),
                "Use a canonical path on a local fixed disk.");
            string p = Path.GetPathRoot(path);
            foreach (string part in path.Substring(p.Length).Split('\\')) {
                p = Path.Combine(p,part);
                FileAttributes attributes;
                try { attributes = File.GetAttributes(p); }
                catch (FileNotFoundException) { break; }
                catch (DirectoryNotFoundException) { break; }
                Require((attributes & (FileAttributes.ReparsePoint | FileAttributes.Offline)) == 0,
                    "Links and offline files are out of scope.");
            }
        }

        static void Label(string s) {
            Require(s != null && Regex.IsMatch(s, @"\A[\p{L}\p{N}][\p{L}\p{N} &_.+-]{0,35}\z") &&
                !s.EndsWith(".") && !s.EndsWith(" "), "Use short, distinct names without path characters.");
        }

        internal static void CheckTile(Tile tile, bool validateFile = true) {
            Label(tile.Label);
            if (Places.Contains(tile.Target) || Regex.IsMatch(tile.Target ?? "",
                @"\A(?:steam://rungameid/[0-9]{1,12}|shell:AppsFolder\\[A-Za-z0-9._-]+![A-Za-z0-9._-]+)\z")) {
                Require(!tile.SignIn, "Places cannot run at sign-in.");
                return;
            }
            LocalSyntax(tile.Target);
            string ext = Path.GetExtension(tile.Target).ToLowerInvariant();
            Require(ext == ".exe" || (ext == ".lnk" && !tile.SignIn),
                "Choose a local application or a manual shortcut. Sign-in requires an executable.");
            if (validateFile) {
                Local(tile.Target);
                Require(File.Exists(tile.Target), "This app moved or is unavailable. Check its local path.");
            }
        }

        internal Settings Read(string preview = null, bool validateFiles = true) {
            if (preview == null) Local(config);
            string file = preview ?? (File.Exists(config) ? config : Path.Combine(Path.GetDirectoryName(script),"example.json"));
            Local(file);
            var settings = json.Deserialize<Settings>(File.ReadAllText(file));
            Require(settings != null && settings.Profiles != null && settings.Profiles.Length > 0 &&
                settings.Profiles.Length <= 8 && settings.Compress != null, "Check profiles and compression list.");
            var names = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
            foreach (var p in settings.Profiles) {
                Label(p.Name);
                Require(names.Add(p.Name) && p.Apps != null && p.Apps.Length <= 24 &&
                    Regex.IsMatch(p.Color ?? "", @"\A#[0-9a-fA-F]{6}\z"), "Check profile name, color and apps.");
                var labels = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
                var targets = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
                foreach (var tile in p.Apps) {
                    CheckTile(tile,validateFiles);
                    Require(labels.Add(tile.Label) && targets.Add(tile.Target), "Duplicate app or label.");
                }
            }
            return settings;
        }

        string Cold(string name) {
            Require(!String.IsNullOrWhiteSpace(name) && Regex.IsMatch(name,
                @"\A(?:Documents|Downloads)\\(?:[^\\/:*?""<>|]+\\)*[^\\/:*?""<>|]+\.(txt|csv|log|json|xml)\z",
                RegexOptions.IgnoreCase) && !name.Split('\\').Any(x => x.EndsWith(".") || x.EndsWith(" ")),
                "Select individual plain data files under Documents or Downloads.");
            string path = Path.Combine(home, name);
            Local(path);
            Require(new DriveInfo(Path.GetPathRoot(path)).DriveFormat == "NTFS", "NTFS required.");
            return path;
        }

        string Link(Change item) {
            Require(item.Kind == "Desktop" || item.Kind == "Startup", "Invalid record.");
            Label(item.Name);
            string path = Path.Combine(item.Kind == "Desktop" ? desktop : startup,
                item.Kind == "Desktop" ? "Stellar.lnk" : "Stellar - " + item.Name + ".lnk");
            Local(path);
            return path;
        }

        static string Hash(string path) {
            using (var f = File.OpenRead(path))
            using (var sha = SHA256.Create()) return Convert.ToBase64String(sha.ComputeHash(f));
        }

        static void SaveLink(string path, string target, string args) {
            dynamic shell = Activator.CreateInstance(Type.GetTypeFromProgID("WScript.Shell", true));
            try {
                dynamic link = shell.CreateShortcut(path);
                try {
                    link.TargetPath = target;
                    link.Arguments = args;
                    link.WorkingDirectory = Path.GetDirectoryName(target);
                    link.Description = "Stellar";
                    link.Save();
                } finally { Marshal.FinalReleaseComObject(link); }
            } finally { Marshal.FinalReleaseComObject(shell); }
        }

        void Write(List<Change> entries) {
            string tmp = Path.Combine(state, Guid.NewGuid().ToString("N") + ".tmp");
            using (var f = new FileStream(tmp, FileMode.CreateNew, FileAccess.Write, FileShare.None)) {
                byte[] data = Encoding.UTF8.GetBytes(json.Serialize(entries));
                f.Write(data,0,data.Length);
                f.Flush(true);
            }
            if (File.Exists(journal)) File.Replace(tmp, journal, null);
            else File.Move(tmp, journal);
        }

        List<Change> Plan(Settings settings, Profile p, List<string> report) {
            Require(!File.Exists(journal), "A rollback record exists. Review Status and roll back first.");
            var list = new List<Change>();
            report.Add("Profile: " + p.Name);
            if (settings.Desktop) list.Add(new Change { Kind="Desktop", Name=p.Name });
            foreach (var tile in p.Apps.Where(t => t.SignIn))
                list.Add(new Change { Kind="Startup", Name=tile.Label });
            foreach (var item in list) {
                string path = Link(item);
                Require(Directory.Exists(Path.GetDirectoryName(path)) && !File.Exists(path) && !Directory.Exists(path),
                    "Missing shortcut directory or destination already occupied: " + path);
                report.Add(item.Kind + " shortcut: " + path + " -> " +
                    (item.Kind == "Desktop" ? script : p.Apps.Single(t=>t.Label == item.Name).Target));
            }
            var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
            foreach (string name in settings.Compress) {
                string path = Cold(name);
                Require(seen.Add(path), "Duplicate compression target.");
                using (var f = File.Open(path,FileMode.Open,FileAccess.Read,FileShare.Read)) {
                    bool compressed;
                    string id = Storage.Inspect(f, out compressed);
                    if (compressed) { report.Add("Already compressed: " + name); continue; }
                    Require(f.Length >= 65536 && f.Length <= 536870912, "Select files from 64 KiB through 512 MiB.");
                    var entry = new Change { Kind="Compress", Name=name, Identity=id, Before=Storage.Bytes(path) };
                    list.Add(entry);
                    report.Add("NTFS compression: " + name + " (" + entry.Before + " bytes before)");
                }
            }
            return list;
        }

        void Apply(List<Change> plan, Profile p, List<string> report) {
            var pending = new List<Change>();
            long saved = 0;
            foreach (var item in plan) {
                if (item.Kind == "Compress") {
                    string path = Cold(item.Name);
                    using (var f = File.Open(path,FileMode.Open,FileAccess.ReadWrite,FileShare.Read)) {
                        bool flag;
                        Require(Storage.Inspect(f,out flag) == item.Identity && !flag &&
                            Storage.Bytes(path) == item.Before, "File changed during planning.");
                        pending.Add(item);
                        Write(pending);
                        Storage.Set(f,true);
                    }
                    long after = Storage.Bytes(path);
                    if (after >= item.Before) {
                        Undo(item);
                        pending.Remove(item);
                        Write(pending);
                        report.Add("Reverted without savings: " + item.Name);
                    } else {
                        saved += item.Before - after;
                        report.Add("After: " + after + " bytes for " + item.Name);
                    }
                } else {
                    string dest = Link(item);
                    string temp = Path.Combine(state,Guid.NewGuid().ToString("N") + ".lnk");
                    try {
                        if (item.Kind == "Desktop") {
                            Local(script);
                            string ps = Path.Combine(Environment.SystemDirectory,@"WindowsPowerShell\v1.0\powershell.exe");
                            SaveLink(temp, ps, "-NoProfile -NonInteractive -STA -WindowStyle Hidden -File \"" + script +
                                "\" -Action Open -Profile \"" + p.Name + "\"");
                        } else {
                            var tile = p.Apps.Single(t=>t.Label == item.Name);
                            CheckTile(tile);
                            SaveLink(temp,tile.Target,"");
                        }
                        item.Identity = Hash(temp);
                        pending.Add(item);
                        Write(pending);
                        File.Move(temp,dest);
                    } finally { if (File.Exists(temp)) File.Delete(temp); }
                }
            }
            if (pending.Count == 0 && File.Exists(journal)) File.Delete(journal);
            report.Add("Net data bytes saved: " + saved);
        }

        void Undo(Change item) {
            if (item.Kind == "Compress") {
                string path = Cold(item.Name);
                using (var f = File.Open(path,FileMode.Open,FileAccess.ReadWrite,FileShare.Read)) {
                    bool flag;
                    Require(Storage.Inspect(f,out flag) == item.Identity, "File replaced. Restore the original first.");
                    if (flag) Storage.Set(f,false);
                }
            } else {
                string path = Link(item);
                if (!File.Exists(path)) return;
                Require(Hash(path) == item.Identity, "Shortcut changed. Move it aside before retrying.");
                File.Delete(path);
            }
        }

        void Rollback(List<string> report) {
            if (!File.Exists(journal)) { report.Add("Nothing to undo."); return; }
            var entries = json.Deserialize<List<Change>>(File.ReadAllText(journal));
            var blocked = new List<string>();
            foreach (var item in entries.ToArray().Reverse()) {
                try { Undo(item); }
                catch (Exception e) { blocked.Add(item.Name + ": " + e.Message); continue; }
                entries.Remove(item);
                Write(entries);
                report.Add("Restored: " + item.Kind + " " + item.Name);
            }
            if (entries.Count == 0) File.Delete(journal);
            if (blocked.Count > 0) throw new IOException("Kept for retry: " + String.Join(" / ",blocked));
        }

        public string[] Run(string action, string profile) {
            return Run(action,profile,null);
        }

        public string[] Run(string action, string profile, string preview) {
            var report = new List<string>();
            if (String.IsNullOrEmpty(preview)) preview=null;
            Require(preview == null || String.Equals(action,"Open",StringComparison.OrdinalIgnoreCase) ||
                String.Equals(action,"Plan",StringComparison.OrdinalIgnoreCase), "Preview files only support Open and Plan.");
            bool open = String.Equals(action,"Open",StringComparison.OrdinalIgnoreCase);
            if (open) {
                var view = Read(preview,false);
                Desktop.Show(view,SelectProfile(view,profile));
                return report.ToArray();
            }
            Local(state);
            Local(journal);
            if (String.Equals(action,"Status",StringComparison.OrdinalIgnoreCase)) {
                report.Add(File.Exists(journal) ? File.ReadAllText(journal) : "No pending rollback.");
                return report.ToArray();
            }
            bool undo = String.Equals(action,"Rollback",StringComparison.OrdinalIgnoreCase);
            if (undo && !File.Exists(journal)) return new [] { "Nothing to undo." };
            if (!undo) {
                Settings settings = Read(preview);
                Profile p = SelectProfile(settings,profile);
                if (String.Equals(action,"Plan",StringComparison.OrdinalIgnoreCase)) {
                    Plan(settings,p,report);
                    report.Add("Preview only. No changes applied.");
                    return report.ToArray();
                }
                Require(String.Equals(action,"Apply",StringComparison.OrdinalIgnoreCase), "Unknown action.");
                Directory.CreateDirectory(state);
                using (Lock()) {
                    var plan = Plan(settings,p,report);
                    try { Apply(plan,p,report); }
                    catch (Exception failure) {
                        try { Rollback(report); }
                        catch (Exception recovery) { throw new AggregateException(failure,recovery); }
                        throw;
                    }
                }
            } else {
                using (Lock()) Rollback(report);
            }
            return report.ToArray();
        }

        static Profile SelectProfile(Settings settings, string profile) {
            return String.IsNullOrEmpty(profile) ? settings.Profiles.First() :
                settings.Profiles.Single(x=>String.Equals(x.Name,profile,StringComparison.OrdinalIgnoreCase));
        }

        FileStream Lock() {
            string path = Path.Combine(state,"session.lock");
            Local(path);
            return new FileStream(path,FileMode.CreateNew,FileAccess.Write,FileShare.None,1,FileOptions.DeleteOnClose);
        }
    }
}
