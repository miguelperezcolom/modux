"""Both XML inputs must reject document type declarations before reading data."""
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

from defusedxml.common import DTDForbidden

import check


class VisualXmlTest(unittest.TestCase):
    def test_plugin_pom(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "plugin").mkdir()
            (root / "plugin/pom.xml").write_text("<!DOCTYPE project><project/>")
            with patch.object(check, "HERE", root / "sample/visual"):
                with self.assertRaises(DTDForbidden):
                    check.main()

    def test_surefire_report(self):
        with TemporaryDirectory() as directory:
            service = Path(directory)
            reports = service / "module/target/surefire-reports"
            reports.mkdir(parents=True)
            (reports / "TEST-example.xml").write_text("<!DOCTYPE testsuite><testsuite/>")
            with patch.object(check.subprocess, "run"):
                with self.assertRaises(DTDForbidden):
                    check.exercise(service, set())


if __name__ == "__main__":
    unittest.main()
