import tempfile
import unittest
from pathlib import Path
from coverage_gate import compare, counters


class CoverageGateTest(unittest.TestCase):
    def test_equal_and_improved(self):
        self.assertTrue(compare({'LINE': (85, 100), 'BRANCH': (75, 100)},
                                {'LINE': (86, 100), 'BRANCH': (3, 4)}))

    def test_tiny_regression_is_not_rounded_away(self):
        self.assertFalse(compare({'LINE': (85000, 100000), 'BRANCH': (3, 4)},
                                 {'LINE': (84999, 100000), 'BRANCH': (3, 4)}))

    def test_branch_regression(self):
        self.assertFalse(compare({'LINE': (9, 10), 'BRANCH': (3, 4)},
                                 {'LINE': (9, 10), 'BRANCH': (2, 3)}))

    def test_missing_or_invalid_baseline(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / 'report.xml'
            with self.assertRaises(OSError):
                counters(path)
            path.write_text('<report><counter type="LINE" covered="0" missed="0"/></report>')
            with self.assertRaises(ValueError):
                counters(path)


if __name__ == '__main__':
    unittest.main()
