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
    public sealed class Placement {
        public double X {get;set;}
        public double Y {get;set;}
        public double W {get;set;}
        public double H {get;set;}
        public bool Maximized {get;set;}
        public int SnapSide {get;set;}
    }
    public sealed class Position {
        public double X {get;set;}
        public double Y {get;set;}
    }
    public sealed class Layout {
        public Dictionary<string,Placement> Windows {get;set;}
        public Dictionary<string,Position> Positions {get;set;}
        public bool Free {get;set;}
        public bool Large {get;set;}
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
        public bool ReduceMotion {get;set;}
        public int ScalePercent {get;set;}
        public List<string> Favorites {get;set;}
        public bool Continuous {get;set;}
        public string First {get;set;}
        public Dictionary<string,int> Cells {get;set;}
        public Dictionary<string,List<string>> Pins {get;set;}
    }

    internal sealed class LayoutFile {
        readonly JavaScriptSerializer json=new JavaScriptSerializer { MaxJsonLength=65536 };
        readonly string file,folder;
        const string Format="Stellar.Desktop/1";
        string prior;
        internal Space[] Spaces {get;private set;}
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
            this.folder=folder;
            Spaces=CatalogFromDisk();
            file=Path.Combine(folder,"Desktop.layout.json");
        }
        Space[] CatalogFromDisk() {
            string src=Path.Combine(folder,"Desktop.local.json");
            if(!File.Exists(src)) src=Path.Combine(folder,"Desktop.example.json");
            Ordinary(src);
            var spaces=json.Deserialize<Catalog>(File.ReadAllText(src)).Profiles;
            if(spaces==null || spaces.Length<1 || spaces.Length>8 ||
                spaces.Any(s=>s==null || !Valid(s.Name) || s.Apps==null || s.Apps.Length>24 ||
                s.Apps.Any(a=>a==null || !Valid(a.Label)) ||
                s.Apps.Select(a=>a.Label).Distinct().Count()!=s.Apps.Length) ||
                spaces.Select(s=>s.Name).Distinct().Count()!=spaces.Length)
                throw new InvalidDataException("Check the desktop labels.");
            return spaces;
        }
        internal void Refresh(Layout layout) {
            Space[] incoming=CatalogFromDisk();
            Reconcile(layout,incoming);
            Spaces=incoming;
        }
        // Keep assignments for surviving shortcuts before finding slots for new ones.
        static void Reconcile(Layout layout,Space[] spaces) {
            var cells=new Dictionary<string,int>();
            var pins=new Dictionary<string,List<string>>();
            foreach(var space in spaces) {
                var used=new HashSet<int>();
                var keys=space.Apps.Select(a=>space.Name+"|"+a.Label).ToArray();
                foreach(string key in keys) {
                    int slot;
                    if(!layout.Cells.TryGetValue(key,out slot))continue;
                    if(slot<0 || slot>=24 || !used.Add(slot))throw new InvalidDataException();
                    cells.Add(key,slot);
                }
                foreach(string key in keys.Where(k=>!cells.ContainsKey(k))){
                    int slot=Enumerable.Range(0,24).First(i=>!used.Contains(i));
                    cells.Add(key,slot);used.Add(slot);
                }
                List<string> priorPins;
                if(!layout.Pins.TryGetValue(space.Name,out priorPins))priorPins=space.Apps.Take(3).Select(a=>a.Label).ToList();
                if(priorPins.Count>6 || priorPins.Distinct().Count()!=priorPins.Count)throw new InvalidDataException();
                pins.Add(space.Name,priorPins.Where(label=>space.Apps.Any(a=>a.Label==label)).ToList());
            }
            layout.Positions=layout.Positions.Where(p=>cells.ContainsKey(p.Key) && p.Value!=null &&
                p.Value.X>=0 && p.Value.X<=1 && p.Value.Y>=0 && p.Value.Y<=1).ToDictionary(p=>p.Key,p=>p.Value);
            layout.Cells=cells;layout.Pins=pins;
            layout.Favorites=(layout.Favorites??new List<string>()).Where(k=>k!=null && cells.ContainsKey(k)).Distinct().ToList();
            if(!pins.ContainsKey(layout.First))layout.First=spaces[0].Name;
        }

        internal Layout Defaults() {
            var d=new Layout { Format=Format, ScalePercent=100, Favorites=new List<string>(), First=Spaces[0].Name, Pictures=new Dictionary<string,Backdrop>(),
                Windows=new Dictionary<string,Placement>(),Positions=new Dictionary<string,Position>(),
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
                if(!new[]{90,100,110,125,150}.Contains(x.ScalePercent))x.ScalePercent=100;
                if(x.Borders==null) x.Borders=new Dictionary<string,bool>();
                if(x.Pictures==null) x.Pictures=new Dictionary<string,Backdrop>();
                if(x.Windows==null)x.Windows=new Dictionary<string,Placement>();
                if(x.Positions==null)x.Positions=new Dictionary<string,Position>();
                if(x.Format!=Format || x.Theme<0 || x.Theme>2 || x.Pins==null || x.Cells==null ||
                   !Valid(x.First) || x.Pins.Count<1 || !x.Pins.ContainsKey(x.First))
                    throw new InvalidDataException();
                foreach(var pair in x.Windows) {
                    var p=pair.Value;
                    if(p==null || p.W<=0 || p.H<=0 || new[]{p.X,p.Y,p.W,p.H}.Any(v=>Double.IsNaN(v)||Double.IsInfinity(v)))
                        throw new InvalidDataException();
                    if(p.SnapSide < -1 || p.SnapSide > 1)p.SnapSide=0;
                }
                Reconcile(x,Spaces);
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
