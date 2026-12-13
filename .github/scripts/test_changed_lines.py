"""r51 unit tests for changed_lines.py: python3 -m unittest discover -s .github/scripts -p 'test_*.py'"""
import os, sys, unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import changed_lines as cl  # noqa: E402

DIFF = """diff --git a/app/A.kt b/app/A.kt
--- a/app/A.kt
+++ b/app/A.kt
@@ -3,0 +4,2 @@ fun a() {
+val x  = 1
+val y = 2
@@ -10 +12 @@
-old
+new
diff --git a/app/Gone.kt b/app/Gone.kt
--- a/app/Gone.kt
+++ /dev/null
@@ -1,3 +0,0 @@
-gone
diff --git a/app/Del.kt b/app/Del.kt
--- a/app/Del.kt
+++ b/app/Del.kt
@@ -5,2 +4,0 @@
-removed only
"""


class ChangedLinesTest(unittest.TestCase):
    def test_added_and_edited_lines_per_file(self):
        c = cl.changed_lines(DIFF)
        self.assertEqual({4, 5, 12}, c["app/A.kt"])
        self.assertNotIn("app/Gone.kt", c)  # deleted file
        self.assertEqual(set(), c.get("app/Del.kt", set()))  # only removals: nothing to check

    def test_only_findings_on_changed_lines_count(self):
        report = [{"file": "app/A.kt", "errors": [
            {"line": 4, "column": 6, "rule": "standard:no-multi-spaces", "message": "Unnecessary long whitespace"},
            {"line": 7, "column": 1, "rule": "standard:no-multi-spaces", "message": "old finding"}]},
            {"file": "app/Other.kt", "errors": [{"line": 4, "column": 1, "rule": "r", "message": "m"}]}]
        hits = cl.findings_on(cl.changed_lines(DIFF), report)
        self.assertEqual([("app/A.kt", 4, 6, "standard:no-multi-spaces", "Unnecessary long whitespace")], hits)


if __name__ == "__main__":
    unittest.main()
