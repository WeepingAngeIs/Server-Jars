"""On-demand temperature panel for Stellar."""
from datetime import datetime
from threading import Thread

from PyQt6.QtCore import Qt, QEvent, QTimer, QProcess, pyqtSignal
from PyQt6.QtGui import QColor
from PyQt6.QtWidgets import (
    QDialog, QLabel, QHBoxLayout, QVBoxLayout, QTableWidget, QTableWidgetItem,
    QHeaderView, QPushButton, QMessageBox, QSpinBox, QScrollArea, QWidget
)
import thermals
import target


def both(c):
    return f"{c} °C  /  {c*1.8+32:.1f} °F"


class Temperatures(QDialog):
    ready = pyqtSignal(int, object, object, object)

    def __init__(self, parent):
        super().__init__(parent)
        self.setWindowTitle("Stellar · Temperatures")
        self.setWindowModality(Qt.WindowModality.WindowModal)
        self.setStyleSheet(parent.styleSheet()+"""
            QPushButton { padding:6px 11px; }
            QPushButton:focus { padding:5px 10px; }
            QPushButton:checked { background:#804768; }
            QPushButton:disabled, QSpinBox:disabled {color:#b4a4bd; background:#372942}
            QPushButton#refresh:enabled {background:#8edde0; color:#251632}
            QSpinBox {border-radius:8px; padding:6px; background:#493556; font-weight:bold}
            QTableWidget {border:1px solid #564162; background:#30213e; alternate-background-color:#39274a}
            QHeaderView::section {background:#50345a; color:#ffe6f2; padding:7px; border:none}
        """)
        box=QVBoxLayout(self)
        box.setContentsMargins(0,0,0,0)
        area=QScrollArea()
        area.setWidgetResizable(True)
        box.addWidget(area)
        pane=QWidget()
        area.setWidget(pane)
        root=QVBoxLayout(pane)
        root.setContentsMargins(22,16,22,18)
        root.setSpacing(11)

        def line():
            row=QHBoxLayout()
            root.addLayout(row)
            return row

        def label(parent, msg, style="note"):
            item=QLabel(msg)
            item.setObjectName(style)
            item.setWordWrap(True)
            parent.addWidget(item)
            return item

        def button(row, text, callback, switch=False):
            b=QPushButton(text)
            b.setAutoDefault(False)
            b.setCheckable(switch)
            b.clicked.connect(callback)
            row.addWidget(b)
            return b

        row=line()
        label(row,"Temperatures","title").setWordWrap(False)
        row.addStretch()
        self.units=button(row,"Use °F",self.draw,True)
        self.status=label(root,"Reading available sensors…")
        self.table=QTableWidget(0,4)
        self.table.setHorizontalHeaderLabels(["Sensor","Sample","Peak","Change"])
        self.table.horizontalHeaderItem(3).setToolTip("Difference from the pinned sample. pp means percentage points.")
        header=self.table.horizontalHeader()
        header.setSectionResizeMode(0,QHeaderView.ResizeMode.Stretch)
        for i in (1,2,3):
            header.setSectionResizeMode(i,QHeaderView.ResizeMode.ResizeToContents)
        self.table.setColumnHidden(3,True)
        self.table.verticalHeader().hide()
        self.table.setShowGrid(False)
        self.table.setAlternatingRowColors(True)
        self.table.setEditTriggers(QTableWidget.EditTrigger.NoEditTriggers)
        self.table.setMinimumHeight(130)
        self.table.setAccessibleName("Current readings and peaks since opening or resetting")
        root.addWidget(self.table,1)
        row=line()
        self.refresh=button(row,"Refresh",self.read)
        self.refresh.setObjectName("refresh")
        self.live=button(row,"Live · 6 s",self.schedule,True)
        self.pin=button(row,"Pin sample",self.toggle_pin)
        self.pin.setEnabled(False)
        self.pin.setToolTip("Keep this reading for comparison. Refresh after playing to see the change.")
        button(row,"Reset peaks",self.reset)
        row.addStretch()
        button(row,"Close",self.reject)

        self.title=label(root,"CPU throttle target","label")
        self.explain=label(root,"Checking for adjustable Intel thermal controls…")
        row=line()
        self.pick=QSpinBox()
        self.pick.setSuffix(" °C")
        self.pick.setAccessibleName("New CPU throttle target in Celsius")
        self.pick.valueChanged.connect(self.convert)
        row.addWidget(self.pick)
        self.fahrenheit=label(row,"")
        row.addStretch()
        self.apply=button(row,"Lower target",lambda:self.confirm(False))
        self.undo=button(row,"Restore",lambda:self.confirm(True))
        self.result=label(root,"")
        self.result.hide()
        self.worker=QProcess(self)
        self.worker.finished.connect(self.finished_write)
        self.worker.errorOccurred.connect(self.failed_write)
        self.timer=QTimer(self)
        self.timer.setInterval(6000)
        self.timer.timeout.connect(self.read)
        self.ready.connect(self.received)
        self.reading=self.writing=False
        self.session=0
        self.last=self.pinned_at=""
        self.baseline={}
        self.peak_times={}
        self.rows=[]
        self.peaks={}
        self.controls(None,None)
        size=self.screen().availableGeometry()
        self.resize(min(672,size.width()-40),min(584,size.height()-65))

    def showEvent(self,event):
        super().showEvent(event)
        self.read()

    def hideEvent(self,event):
        self.session+=1
        self.timer.stop()
        self.live.setChecked(False)
        self.rows=[]
        self.peaks={}
        self.baseline.clear()
        self.peak_times.clear()
        self.last=self.pinned_at=""
        self.controls(None,None)
        self.result.hide()
        self.draw()
        super().hideEvent(event)

    def changeEvent(self,event):
        super().changeEvent(event)
        if hasattr(self,"session") and event.type() in (QEvent.Type.ActivationChange,QEvent.Type.WindowStateChange):
            self.schedule()

    def schedule(self):
        if self.live.isChecked() and self.isVisible() and self.isActiveWindow() and not self.isMinimized() and not self.writing:
            self.timer.start()
        else:
            self.timer.stop()
        self.describe()

    def describe(self):
        if not self.last:
            self.status.setText("Reading available sensors…" if self.reading else "No sensor readings available in this session.")
            return
        details=["Sample "+self.last]
        if self.baseline:
            details.append("Pinned "+self.pinned_at)
        if self.live.isChecked() and not self.timer.isActive():
            details.append("Live paused")
        elif self.reading:
            details.append("Refreshing…")
        elif not self.baseline:
            details.append("Pin to compare after playing")
        self.status.setText("   ·   ".join(details))

    def toggle_pin(self):
        if self.baseline:
            self.baseline.clear()
            self.pinned_at=""
        elif self.rows and not self.reading:
            self.baseline={(k,u):v for k,_,v,u in self.rows}
            self.pinned_at=self.last
        self.draw()

    def read(self):
        if self.reading or self.writing or not self.isVisible() or self.isMinimized():
            return
        self.reading=True
        self.refresh.setEnabled(False)
        self.pin.setEnabled(False)
        self.describe()
        token=self.session
        def sample():
            try:
                rows=thermals.scan()
                d=target.probe()
                old=target.previous(d) if d else None
            except (OSError,ValueError,RuntimeError):
                rows,d,old=[],None,None
            self.ready.emit(token,rows,d,old)
        Thread(target=sample,daemon=True).start()

    def received(self,token,rows,d,old):
        self.reading=False
        self.refresh.setEnabled(not self.writing)
        if not self.isVisible() or self.writing:
            return
        if token!=self.session:
            self.read()
            return
        self.rows=rows
        self.last=datetime.now().strftime("%H:%M:%S") if rows else ""
        self.baseline={(k,u):self.baseline[k,u] for k,_,v,u in rows if (k,u) in self.baseline}
        self.peak_times={k:self.last if k not in self.peaks or v>self.peaks[k]
                         else self.peak_times[k] for k,_,v,_ in rows}
        self.peaks=thermals.update(rows,self.peaks)
        self.draw()
        self.controls(d,old)

    def reset(self):
        self.peaks=thermals.update(self.rows,{})
        self.peak_times={k:self.last for k in self.peaks}
        self.draw()

    def draw(self):
        imperial=self.units.isChecked()
        self.units.setText("Use °C" if imperial else "Use °F")
        self.describe()
        self.pin.setEnabled(bool(self.rows) and not self.reading and not self.writing)
        self.pin.setText("Unpin" if self.baseline else "Pin sample")
        self.table.setColumnHidden(3,not self.baseline)
        entries=[(k,name,thermals.fmt(v,u,imperial),thermals.fmt(self.peaks[k],u,imperial),
                  thermals.delta(v,self.baseline.get((k,u)),u,imperial)) for k,name,v,u in self.rows]
        for prefix in ("GPU","CPU"):
            if not any(n.startswith(prefix) and u=="°C" for k,n,v,u in self.rows):
                entries.insert(0,(None,prefix,"Unavailable","—","—"))
        self.table.setRowCount(len(entries))
        for i,(key,*row) in enumerate(entries):
            for j,value in enumerate(row):
                cell=QTableWidgetItem(value)
                if j==2 and key in self.peak_times:
                    cell.setToolTip("Peak at "+self.peak_times[key]+" · "+value)
                elif j==3 and value!="—":
                    cell.setToolTip("Change since "+self.pinned_at+" · "+value)
                else:
                    cell.setToolTip(value)
                if j:
                    cell.setTextAlignment(Qt.AlignmentFlag.AlignCenter)
                    if value not in ("Unavailable","—"):
                        cell.setForeground(QColor({1:"#8edde0",2:"#ffb4d9",3:"#dbc0ff"}[j]))
                self.table.setItem(i,j,cell)

    def controls(self,d,old):
        same=getattr(self,"device",None)==d
        self.device,self.original=d,old
        self.title.setText("CPU throttle target   ·   "+(both(d.current) if d else "Unavailable"))
        self.explain.setText("The CPU can slow down at this target. Brief spikes can still occur. Changes need administrator approval and unlocked firmware."
                             if d else "No adjustable Intel TCC interface detected. Thermal controls stay off.")
        selectable=d is not None and d.offset<d.ceiling
        self.pick.setEnabled(selectable)
        self.apply.setEnabled(selectable)
        self.undo.setEnabled(old is not None)
        self.undo.setToolTip("Restore "+both(d.tj-old) if old is not None else "No matching change this boot")
        if selectable:
            self.pick.setRange(d.tj-d.ceiling,d.current-1)
            if not same:
                self.pick.setValue(d.current-1)
            self.convert()
        else:
            self.pick.setSpecialValueText("—")
            self.pick.setRange(0,0)
            self.fahrenheit.setText("")

    def convert(self):
        if self.pick.isEnabled():
            self.pick.setSpecialValueText("")
            self.fahrenheit.setText(f"{self.pick.value()*1.8+32:.1f} °F")

    def confirm(self,restore):
        d,old=self.device,self.original
        if not d or self.writing or self.reading or (restore and old is None):
            return
        value=d.tj-old if restore else self.pick.value()
        action="Restore" if restore else "Lower"
        self.timer.stop()
        reply=QMessageBox.question(self,"CPU throttle target",
            f"{action} the target from {both(d.current)} to {both(value)}?\n\n"
            "This changes when the CPU slows down and may affect game performance. "
            "A firmware or profile change may override it. Undo is available during this boot while the setting matches.",
            QMessageBox.StandardButton.Yes | QMessageBox.StandardButton.No,QMessageBox.StandardButton.No)
        if reply!=QMessageBox.StandardButton.Yes:
            self.schedule()
            return
        self.writing=True
        self.timer.stop()
        self.refresh.setEnabled(False)
        self.apply.setEnabled(False)
        self.undo.setEnabled(False)
        self.result.setText("Waiting for authorization and read-back…")
        self.result.show()
        self.worker.start("/usr/bin/pkexec",["/usr/share/stellar/target.py",
                          "restore" if restore else "apply",str(d.current),str(value)])

    def failed_write(self,error):
        if error==QProcess.ProcessError.FailedToStart:
            self.finished_write(-1)

    def finished_write(self,code,*_):
        self.writing=False
        self.result.setText("Target verified by read-back." if code==0 else
            "Target unconfirmed. Check authorization or firmware limits and refresh.")
        self.refresh.setEnabled(True)
        self.read()
        self.schedule()

    def reject(self):
        if not self.writing:
            super().reject()
