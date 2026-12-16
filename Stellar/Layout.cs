using System;
using System.IO;
using System.Collections.Generic;
using System.Linq;
using System.Web.Script.Serialization;

namespace Stellar {
    public sealed class DeskItem { public string Label {get;set;} public string Icon {get;set;} }
    public sealed class Space { public string Name {get;set;} public DeskItem[] Apps {get;set;} }
    public sealed class Catalog { public Space[] Profiles {get;set;} }
    public sealed class Backdrop {
        public string File {get;set;}
        public string Mode {get;set;}
        public int Strength {get;set;}
    }
    public sealed class Layout {
        public bool Night {get;set;}
        public bool BlackBorders {get;set;}
        public bool Flowers {get;set;}
        public bool Raised {get;set;}
        public Dictionary<string,bool> Borders {get;set;}
        public Dictionary<string,Backdrop> Pictures {get;set;}
        public string Format {get;set;}
        public int Theme {get;set;}
        public bool Top {get;set;}
        public bool Left {get;set;}
        public bool MenuFirst {get;set;}
        public bool Compact {get;set;}
        public bool Still {get;set;}
        public bool Continuous {get;set;}
        public string First {get;set;}
        public Dictionary<string,int> Cells {get;set;}
        public Dictionary<string,List<string>> Pins {get;set;}
    }

    internal sealed class LayoutFile {
        readonly JavaScriptSerializer json=new JavaScriptSerializer { MaxJsonLength=65536 };
        readonly string file;
        const string Format="Stellar.Desktop/1";
        string prior;
        internal readonly Space[] Spaces;
        internal bool Blocked;

        static bool Valid(string s) {
            return !String.IsNullOrWhiteSpace(s) && s.Length<=36 && !s.Contains("|") && !s.Any(Char.IsControl);
        }
        static void Ordinary(string path) {
            var info=new FileInfo(path);
            if (info.Length>65536 || (info.Attributes & (FileAttributes.ReparsePoint|FileAttributes.Offline))!=0)
                throw new IOException("Expected a small local file.");
        }
        internal LayoutFile(string folder) {
            string src=Path.Combine(folder,"Desktop.local.json");
            if(!File.Exists(src)) src=Path.Combine(folder,"Desktop.example.json");
            Ordinary(src);
            Spaces=json.Deserialize<Catalog>(File.ReadAllText(src)).Profiles;
            if(Spaces==null || Spaces.Length<1 || Spaces.Length>8 ||
                Spaces.Any(s=>s==null || !Valid(s.Name) || s.Apps==null || s.Apps.Length>24 ||
                s.Apps.Any(a=>a==null || !Valid(a.Label)) ||
                s.Apps.Select(a=>a.Label).Distinct().Count()!=s.Apps.Length) ||
                Spaces.Select(s=>s.Name).Distinct().Count()!=Spaces.Length)
                throw new InvalidDataException("Check the desktop labels.");
            file=Path.Combine(folder,"Desktop.layout.json");
        }

        internal Layout Defaults() {
            var d=new Layout { Format=Format, First=Spaces[0].Name, Pictures=new Dictionary<string,Backdrop>(),
                Borders=new Dictionary<string,bool>(),
                Cells=new Dictionary<string,int>(),Pins=new Dictionary<string,List<string>>() };
            foreach(var s in Spaces) {
                d.Pins.Add(s.Name,s.Apps.Take(3).Select(a=>a.Label).ToList());
                for(int i=0;i<s.Apps.Length;i++) d.Cells.Add(s.Name+"|"+s.Apps[i].Label,i);
            }
            return d;
        }

        internal Layout Read() {
            var d=Defaults();
            if (!File.Exists(file)) return d;
            try {
                Ordinary(file);
                string raw=File.ReadAllText(file);
                Layout x=json.Deserialize<Layout>(raw);
                if(x.Borders==null) x.Borders=new Dictionary<string,bool>();
                if(x.Pictures==null) x.Pictures=new Dictionary<string,Backdrop>();
                if(x.Format!=Format || x.Theme<0 || x.Theme>2 || x.Pins==null || x.Cells==null ||
                   !d.Pins.ContainsKey(x.First) || d.Cells.Count!=x.Cells.Count || d.Pins.Count!=x.Pins.Count)
                    throw new InvalidDataException();
                foreach(var s in Spaces) {
                    var taken=new HashSet<int>();
                    foreach(var app in s.Apps) {
                        int i=x.Cells[s.Name+"|"+app.Label];
                        if(i<0 || i>=24 || !taken.Add(i)) throw new InvalidDataException();
                    }
                    var pins=x.Pins[s.Name];
                    if(pins.Count>6 || pins.Distinct().Count()!=pins.Count ||
                        pins.Any(label=>!s.Apps.Any(a=>a.Label==label))) throw new InvalidDataException();
                }
                prior=raw;
                return x;
            } catch { Blocked=true; return d; }
        }

        void Guard() {
            if(Blocked) throw new IOException();
            if(File.Exists(file)) {
                Ordinary(file);
                if(prior==null || File.ReadAllText(file)!=prior) throw new IOException();
            } else if(prior!=null) throw new IOException();
        }
        internal void Save(Layout x) {
            Guard();
            string raw=json.Serialize(x);
            if(System.Text.Encoding.UTF8.GetByteCount(raw)>65536) throw new InvalidDataException();
            string tmp=file+"."+Guid.NewGuid().ToString("N")+".tmp";
            try {
                using(var f=new FileStream(tmp,FileMode.CreateNew,FileAccess.Write,FileShare.None))
                using(var writer=new StreamWriter(f)) { writer.Write(raw); writer.Flush(); f.Flush(true); }
                Guard();
                if(prior==null) File.Move(tmp,file);
                else File.Replace(tmp,file,null);
                prior=raw;
            } finally { if(File.Exists(tmp)) File.Delete(tmp); }
        }
        internal void Reset() {
            Guard();
            if(prior!=null) File.Delete(file);
            prior=null;
        }
    }
}
