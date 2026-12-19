using System;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Windows.Forms;

namespace Stellar {
    internal static class Desktop {
        static Color Ink = Color.FromArgb(22,23,35);
        static Color Paper = Color.FromArgb(244,245,255);
        static Color Muted = Color.FromArgb(180,185,213);

        static Button Card(string title, int width, int height) {
            var b = new Button {
                Text=title, Width=width, Height=height, Margin=new Padding(0,0,12,12),
                TextAlign=ContentAlignment.MiddleLeft, Padding=new Padding(14,0,6,0),
                BackColor=Color.FromArgb(41,44,63), ForeColor=Paper, UseMnemonic=false,
                AutoEllipsis=true, FlatStyle=FlatStyle.Flat, Cursor=Cursors.Hand
            };
            b.FlatAppearance.BorderSize=0;
            b.FlatAppearance.MouseOverBackColor=Color.FromArgb(68,71,98);
            return b;
        }

        internal static ProcessStartInfo Target(Tile tile) {
            Session.CheckTile(tile);
            string target=tile.Target;
            switch(target) {
                case "@Startup": target="ms-settings:startupapps"; break;
                case "@Documents": target=Environment.GetFolderPath(Environment.SpecialFolder.MyDocuments); break;
                case "@Pictures": target=Environment.GetFolderPath(Environment.SpecialFolder.MyPictures); break;
                case "@Music": target=Environment.GetFolderPath(Environment.SpecialFolder.MyMusic); break;
                case "@Desktop": target=Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory); break;
            }
            var info=new ProcessStartInfo(target) { UseShellExecute=true };
            if (target.StartsWith("shell:AppsFolder\\",StringComparison.Ordinal))
                info=new ProcessStartInfo(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Windows),
                    "explorer.exe"),target) { UseShellExecute=true };
            if (Path.IsPathRooted(target) && File.Exists(target)) info.WorkingDirectory=Path.GetDirectoryName(target);
            return info;
        }

        internal static void Launch(ProcessStartInfo info) {
            using (var process=Process.Start(info)) { }
        }

        internal static Form Build(Settings settings, Profile selected) {
            return Build(settings,selected,Launch);
        }

        internal static Form Build(Settings settings, Profile selected, Action<ProcessStartInfo> launch) {
            var window=new Form {
                Text="Stellar", BackColor=Ink, ForeColor=Paper, StartPosition=FormStartPosition.CenterScreen,
                ClientSize=new Size(794,500), MinimumSize=new Size(548,390),
                Font=new Font("Segoe UI",11), AutoScaleMode=AutoScaleMode.Dpi
            };
            var title=new Label {
                Text="Stellar", Font=new Font("Segoe UI Semibold",24), Dock=DockStyle.Top,
                Height=84, Padding=new Padding(25,0,0,0), TextAlign=ContentAlignment.MiddleLeft
            };
            var tabs=new FlowLayoutPanel {
                Dock=DockStyle.Top, Padding=new Padding(30,0,0,0), Height=70, WrapContents=false, AutoScroll=true
            };
            var cards=new FlowLayoutPanel {
                Dock=DockStyle.Fill, Padding=new Padding(30,16,8,8), AutoScroll=true
            };
            var footer=new Label {
                Dock=DockStyle.Bottom, ForeColor=Muted, Height=52,
                TextAlign=ContentAlignment.MiddleLeft, Padding=new Padding(28,0,0,0)
            };
            window.Controls.AddRange(new Control[]{ cards,footer,tabs,title });
            Action<Profile> choose = delegate(Profile p) {
                var accent=ColorTranslator.FromHtml(p.Color);
                foreach (Button tab in tabs.Controls) {
                    bool active=tab.Tag==p;
                    tab.BackColor=active ? accent : Ink;
                    tab.ForeColor=active ? (accent.GetBrightness() > 0.54 ? Ink : Paper) : Muted;
                    tab.FlatAppearance.MouseOverBackColor=active ? accent : Color.FromArgb(41,44,63);
                }
                cards.SuspendLayout();
                while(cards.Controls.Count>0) cards.Controls[0].Dispose();
                foreach (var app in p.Apps) {
                    Tile item=app;
                    var button=Card(item.Label,230,84);
                    button.FlatAppearance.BorderSize=1;
                    button.FlatAppearance.BorderColor=Color.FromArgb(64,67,89);
                    button.AccessibleDescription=item.Target;
                    button.Click += delegate {
                        try {
                            launch(Target(item));
                            if (item.CloseAfterLaunch) window.Close();
                        } catch (Exception) {
                            footer.Text="Could not open " + item.Label + ". Check its path or app installation.";
                        }
                    };
                    cards.Controls.Add(button);
                }
                cards.ResumeLayout();
                title.ForeColor=accent;
                footer.Text=p.Name+"    /    "+p.Apps.Length+" items     \u00b7     Esc to close";
            };
            foreach (var profile in settings.Profiles) {
                Profile page=profile;
                var tab=Card(page.Name,Math.Max(118,TextRenderer.MeasureText(page.Name,window.Font).Width+40),42);
                tab.Tag=page;
                tab.Click += delegate { choose(page); };
                tabs.Controls.Add(tab);
            }
            choose(selected);
            window.KeyPreview=true;
            window.KeyDown += delegate(object sender, KeyEventArgs e) {
                if(e.KeyCode==Keys.Escape) window.Close();
            };
            return window;
        }

        internal static void Show(Settings settings, Profile selected) {
            Application.EnableVisualStyles();
            using (var window=Build(settings,selected)) Application.Run(window);
        }
    }
}
