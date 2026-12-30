"""Stellar live session tools. Everything runs as the temporary desktop user."""
from pathlib import Path
import sys
from PyQt6.QtCore import QTimer, QProcess, QSize
from PyQt6.QtGui import QIcon, QKeySequence, QShortcut
from PyQt6.QtWidgets import (QApplication, QLabel, QPushButton, QHBoxLayout,
                             QVBoxLayout, QWidget, QFileDialog, QFrame)

base = Path(__file__).resolve().parent
style = """
QWidget {color:#fff0fa; background:#241a34; font: 11pt 'Noto Sans'}
QLabel#title {font-size:26pt; font-weight:700}
QLabel#label {font-weight:600; color:#ffb4d9}
QLabel#note {font-size:10pt; color:#e7cfec}
QPushButton {background:#3e2b50;border:1px solid #654568; border-radius:12px;
 padding:10px 12px; min-height:24px; font-weight:600}
QPushButton:hover {background:#57365d}
QPushButton:focus {border:2px solid #ffbada; padding:9px 11px}
QPushButton:pressed {background:#744963}
QPushButton#primary {color:#331d3a;background:#ffacd3}
QPushButton#primary:hover {background:#ffd1e6}
QFrame#rule {background:#543953}
"""

class Home(QWidget):
    def __init__(self):
        super().__init__()
        self.setWindowTitle("Stellar")
        self.setWindowIcon(QIcon(str(base/"stellar.svg")))
        self.setStyleSheet(style)
        root=QVBoxLayout(self)
        root.setContentsMargins(26,22,26,22)
        root.setSpacing(14)
        brand=QHBoxLayout()
        logo=QLabel()
        logo.setPixmap(self.windowIcon().pixmap(58,58))
        brand.addWidget(logo)
        brand.addSpacing(9)
        title=QLabel("Stellar")
        title.setObjectName("title")
        brand.addWidget(title,1)
        live=QLabel("LIVE SESSION")
        live.setObjectName("label")
        brand.addWidget(live)
        root.addLayout(brand)
        subtitle=QLabel("You’re running from a live image. Changes disappear on shutdown.")
        subtitle.setWordWrap(True)
        subtitle.setObjectName("note")
        root.addWidget(subtitle)
        line=QFrame()
        line.setObjectName("rule")
        line.setFixedHeight(1)
        root.addWidget(line)
        apps=QHBoxLayout()
        for title,icon,cmd,key in [
            ("Files","folder","dolphin","Alt+F"),
            ("System Monitor","utilities-system-monitor","plasma-systemmonitor","Alt+M"),
            ("Settings","configure","systemsettings","Alt+S")]:
            button=QPushButton(QIcon.fromTheme(icon),title)
            button.setIconSize(QSize(21,21))
            button.setToolTip(key)
            button.clicked.connect(lambda _,exe=cmd:self.launch(exe))
            QShortcut(QKeySequence(key),self,activated=button.click)
            apps.addWidget(button)
        root.addLayout(apps)
        temps=QPushButton(QIcon.fromTheme("temperature-normal"),"Show temperatures   ·   Alt+T")
        temps.clicked.connect(self.temperatures)
        QShortcut(QKeySequence("Alt+T"),self,activated=temps.click)
        tools=QHBoxLayout()
        tools.addWidget(temps)
        gear=QPushButton(QIcon.fromTheme("audio-headphones"),"Gear check   ·   Alt+G")
        gear.clicked.connect(self.gear_check)
        QShortcut(QKeySequence("Alt+G"),self,activated=gear.click)
        tools.addWidget(gear)
        root.addLayout(tools)
        label=QLabel("Wallpaper")
        label.setObjectName("label")
        root.addWidget(label)
        row=QHBoxLayout()
        self.choices=[]
        for title,name in [("Moonlight","night.png"),("Blossom","bloom.png")]:
            btn=QPushButton(QIcon(str(base/name)),title)
            btn.setIconSize(QSize(64,40))
            btn.clicked.connect(lambda _,n=name:self.set_picture(base/n))
            self.choices.append(btn)
            row.addWidget(btn,1)
        QShortcut(QKeySequence("Alt+B"),self,activated=self.choices[1].click)
        QShortcut(QKeySequence("Alt+N"),self,activated=self.choices[0].click)
        custom=QPushButton("Choose image…")
        custom.clicked.connect(self.pick_picture)
        custom.setMinimumHeight(40)
        row.addWidget(custom)
        self.choices.append(custom)
        root.addLayout(row)
        self.status=QLabel("Use the flower menu to reopen Stellar.")
        self.status.setWordWrap(True)
        self.status.setObjectName("note")
        root.addWidget(self.status)
        done=QPushButton("Explore the desktop")
        done.setObjectName("primary")
        done.clicked.connect(self.close)
        root.addWidget(done)
        QShortcut(QKeySequence("Escape"),self,activated=self.close)
        self.resize(570,self.sizeHint().height())
        self.proc=QProcess(self)
        self.proc.finished.connect(self.finish)
        self.proc.errorOccurred.connect(self.failed)
        self.first=Path.home()/".config"/"stellar-first-run"
        self.attempt=0
        if not self.first.exists():
            QTimer.singleShot(350,self.setup)

    def gear_check(self):
        from gear_dialog import GearCheck
        if not hasattr(self,"gear"):
            self.gear=GearCheck(self)
        self.gear.show()
        self.gear.raise_()
        self.gear.activateWindow()

    def temperatures(self):
        from heat import Temperatures
        if not hasattr(self,"heat"):
            self.heat=Temperatures(self)
        self.heat.show()
        self.heat.raise_()
        self.heat.activateWindow()

    def launch(self,exe):
        ok,_=QProcess.startDetached("/usr/bin/"+exe,[])
        if not ok:
            self.status.setText("Could not start "+exe+". Try the application menu.")

    def pick_picture(self):
        name,_=QFileDialog.getOpenFileName(self,"Wallpaper",str(Path.home()),
                                         "Images (*.png *.jpg *.jpeg *.webp *.PNG *.JPG)")
        if name:
            self.set_picture(Path(name))

    def setup(self):
        self.attempt+=1
        self.proc.start("/usr/bin/qdbus6",["org.kde.plasmashell","/PlasmaShell",
            "org.kde.PlasmaShell.evaluateScript",
            """var ps=panels(); if (!ps.length || !desktops().length) { print('waiting'); }
            else {for (const panel of ps) {panel.height = 54;
                for (const w of panel.widgets()) {
                  if (w.type === 'org.kde.plasma.kickoff') {
                    w.currentConfigGroup=['General']; w.writeConfig('icon','stellar');
                  }
                  if (w.type === 'org.kde.plasma.icontasks' || w.type === 'org.kde.plasma.taskmanager') {
                    w.currentConfigGroup=['General'];
                    w.writeConfig('launchers', ['applications:stellar.desktop',
                      'applications:org.kde.dolphin.desktop',
                      'applications:org.kde.plasma-systemmonitor.desktop',
                      'applications:systemsettings.desktop','applications:org.kde.konsole.desktop']);
                  }
                }
            } print('ready'); }"""])

    def set_picture(self,path):
        if self.proc.state()!=QProcess.ProcessState.NotRunning:
            return
        for b in self.choices:b.setEnabled(False)
        self.proc.start("/usr/bin/plasma-apply-wallpaperimage",[str(path)])

    def failed(self,*_):
        for b in self.choices:b.setEnabled(True)
        self.status.setText("Use Desktop and Wallpaper from the desktop menu to change the image.")

    def finish(self,code,*_):
        if self.proc.program().endswith("qdbus6"):
            if code or b"ready" not in bytes(self.proc.readAllStandardOutput()):
                if self.attempt<30:
                    QTimer.singleShot(700,self.setup)
                    return
            self.set_picture(base/"night.png")
            return
        for b in self.choices:b.setEnabled(True)
        if code:
            self.failed()
        else:
            self.first.touch()
            self.status.setText("Wallpaper applied for this session. Reopen Stellar from the app menu.")

if __name__=="__main__":
    app=QApplication(sys.argv)
    app.setDesktopFileName("stellar")
    window=Home()
    window.show()
    sys.exit(app.exec())
