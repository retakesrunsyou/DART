"""Keep log delivery independent from how often the launcher paints."""
import unittest

from PySide6.QtTest import QSignalSpy, QTest
from PySide6.QtWidgets import QApplication

from peregrine.ui.window import GameConsole


class GameConsoleTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.app = QApplication.instance() or QApplication(["test", "-platform", "offscreen"])

    def setUp(self):
        self.widget = GameConsole()
        self.addCleanup(self.widget.deleteLater)
        self.addCleanup(self.widget.close)

    def test_hidden_backlog(self):
        c = self.widget
        edits = QSignalSpy(c.textChanged)
        for i in range(5000):
            c.add_line(str(i))
        self.assertEqual(edits.count(), 0)
        self.assertFalse(c._flush.isActive())
        c.show()
        self.assertEqual(c.toPlainText().splitlines(), [str(i) for i in range(1000, 5000)])
        self.assertEqual(edits.count(), 1)

    def test_batch_and_clear_between_launches(self):
        c = self.widget
        c.show()
        edits = QSignalSpy(c.textChanged)
        for line in ["one", "", "three"]:
            c.add_line(line)
        self.assertEqual(edits.count(), 0)
        QTest.qWait(100)
        self.assertEqual(edits.count(), 1)
        self.assertEqual(c.toPlainText(), "one\n\nthree")
        c.add_line("before hide")
        c.hide()
        c.add_line("hidden")
        self.assertFalse(c._flush.isActive())
        c.show()
        self.assertTrue(c.toPlainText().endswith("before hide\nhidden"))
        c.add_line("late")
        c.clear()
        c.hide()
        c.add_line("new launch")
        c.show()
        self.assertEqual(c.toPlainText(), "new launch")
