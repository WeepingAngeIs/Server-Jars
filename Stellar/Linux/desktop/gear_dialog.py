from datetime import datetime
from threading import Thread
from PyQt6.QtCore import Qt, pyqtSignal
from PyQt6.QtGui import QKeySequence, QShortcut
from PyQt6.QtWidgets import (QDialog, QVBoxLayout, QHBoxLayout, QLabel, QPushButton, QWidget,
                             QScrollArea, QGridLayout, QFrame, QApplication)
import gear


class GearCheck(QDialog):
    ready=pyqtSignal(int,object)

    def __init__(self,parent):
        super().__init__(parent)
        self.setWindowTitle("Stellar · Gear check")
        self.setWindowModality(Qt.WindowModality.WindowModal)
        self.setStyleSheet(parent.styleSheet()+"""
            QFrame#card {background:#39294b; border-radius:14px; border:1px solid #5d406b}
            QFrame#card QLabel {background:transparent}
            QLabel#value {font-size:14pt; font-weight:600;color:#96e3df}
            QLabel#muted {font-size:14pt; font-weight:600;color:#ffcc87}
            QPushButton#check {background:#c7b1ff; color:#28183b}
            QPushButton:disabled {color:#a091aa}
        """)
        self.version=0
        self.busy=False
        self.reveal=False
        root=QVBoxLayout(self)
        root.setContentsMargins(0,0,0,0)
        scroll=QScrollArea()
        scroll.setWidgetResizable(True)
        root.addWidget(scroll)
        surface=QWidget()
        scroll.setWidget(surface)
        box=QVBoxLayout(surface)
        box.setContentsMargins(22,18,22,18)
        box.setSpacing(10)

        def label(layout,title,style):
            item=QLabel(title)
            item.setTextFormat(Qt.TextFormat.PlainText)
            item.setObjectName(style)
            item.setWordWrap(True)
            layout.addWidget(item)
            return item

        label(box,"Gear check","title")
        self.stamp=label(box,"","note")
        grid=QGridLayout()
        box.addLayout(grid)
        self.cards=[]
        for i,title in enumerate(("Audio output","Microphone","Available memory","Free session space","Primary desktop")):
            card=QFrame()
            card.setObjectName("card")
            group=QVBoxLayout(card)
            group.setContentsMargins(12,8,12,10)
            label(group,title,"label")
            value=label(group,"—","value")
            name=label(group,"","note")
            name.hide()
            self.cards.append((value,name))
            grid.addWidget(card,i//2,i%2,1,2 if i==4 else 1)
        grid.setColumnStretch(0,1)
        grid.setColumnStretch(1,1)
        label(box,"System volume and mute settings only. Games and VR may use other devices. "
                  "The desktop rate is separate from game FPS. Session storage is temporary.","note")
        controls=QHBoxLayout()
        box.addLayout(controls)
        self.refresh=QPushButton("Refresh")
        self.refresh.setObjectName("check")
        self.names=QPushButton("Show names")
        self.refresh.clicked.connect(self.read)
        self.names.clicked.connect(self.toggle)
        QShortcut(QKeySequence("Ctrl+R"),self,activated=self.refresh.click)
        close=QPushButton("Close")
        close.clicked.connect(self.reject)
        for button in (self.refresh,self.names,close):
            button.setAutoDefault(False)
            controls.addWidget(button)
        area=self.screen().availableGeometry()
        self.resize(min(area.width()-40,610),min(area.height()-60,540))
        self.ready.connect(self.finish)

    def toggle(self):
        if self.busy:
            return
        self.reveal=not self.reveal
        self.names.setText("Hide names" if self.reveal else "Show names")
        if self.reveal:
            self.read()
        else:
            self.clear_names()

    def clear_names(self):
        for _,name in self.cards:
            name.clear()
            name.hide()

    def hideEvent(self,event):
        self.version+=1
        self.clear_names()
        self.names.setText("Show names")
        self.reveal=False
        for value,_ in self.cards:
            value.setText("—")
        self.stamp.clear()
        super().hideEvent(event)

    def showEvent(self,event):
        super().showEvent(event)
        self.read()

    def read(self):
        if self.busy or not self.isVisible():
            return
        self.busy=True
        self.stamp.setText("Reading system settings…")
        self.names.setEnabled(False)
        self.refresh.setEnabled(False)
        self.clear_names()
        for value,_ in self.cards:
            value.setText("—")
        token=self.version
        reveal=self.reveal
        def collect():
            try:
                values=gear.snapshot(reveal)
            except Exception:
                values=((gear.UNKNOWN,""),)*4
            self.ready.emit(token,values)
        Thread(target=collect,daemon=True).start()

    def finish(self,token,values):
        self.busy=False
        self.refresh.setEnabled(True)
        self.names.setEnabled(True)
        if not self.isVisible():
            return
        if token!=self.version:
            self.read()
            return
        screen=QApplication.primaryScreen()
        summary=gear.UNKNOWN
        if screen:
            size=screen.size()
            ratio=screen.devicePixelRatio()
            summary=gear.display(round(size.width()*ratio),round(size.height()*ratio),screen.refreshRate())
        for (value,name),(reading,detail) in zip(self.cards,(*values,(summary,""))):
            value.setObjectName("muted" if reading.startswith("Muted") or reading=="0%" else "value")
            value.style().unpolish(value)
            value.style().polish(value)
            value.setText(reading)
            if detail and self.reveal:
                name.setText(detail)
                name.show()
        self.stamp.setText("Checked "+datetime.now().strftime("%H:%M:%S")+"    ·    Refresh after changing devices")
