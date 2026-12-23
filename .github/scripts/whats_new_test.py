"""Checks which "What's new" line each app gets. Run: python3 .github/scripts/whats_new_test.py"""
import unittest

from whats_new import line_for

TITLE = "Moving a folder keeps its dates (#1)"


class WhatsNewTest(unittest.TestCase):
    def test_computer_news_stays_out_of_android(self):
        # PR #240 changed shared/ for the computer apps, and its line reached Android's build 373.
        body = "Text\r\nWhat's new: 💬 Mac and Windows: closing the app no longer loses your question\r\n"
        self.assertIsNone(line_for("android", TITLE, body))
        said = "💬 Mac and Windows: closing the app no longer loses your question"
        self.assertEqual(said, line_for("mac", TITLE, body))
        self.assertEqual(said, line_for("windows", TITLE, body))

    def test_a_computer_title_stays_out_too(self):
        for title in ("Closing the computer app keeps the question (#2)", "Undo on Windows works (#3)", "Fix the desktop app"):
            self.assertIsNone(line_for("android", title, ""), title)

    def test_a_shared_line_goes_to_every_app(self):
        for app in ("android", "mac", "windows"):
            self.assertEqual("📁 Dates stay", line_for(app, TITLE, "**What's new:** 📁 Dates stay"))
            self.assertEqual("📁 Dates stay", line_for(app, TITLE, "**What's new**: 📁 Dates stay"))

    def test_each_app_can_have_its_own_line(self):
        body = "What's new on Android: 📱 For phones\nWhat's new on Mac and Windows: 💻 For computers"
        self.assertEqual("📱 For phones", line_for("android", TITLE, body))
        self.assertEqual("💻 For computers", line_for("mac", TITLE, body))
        self.assertEqual("💻 For computers", line_for("windows", TITLE, body))

    def test_a_line_for_another_app_only_is_not_replaced_by_the_title(self):
        self.assertIsNone(line_for("android", TITLE, "What's new on Mac: 💻 Faster"))
        self.assertIsNone(line_for("windows", TITLE, "What's new on Mac: 💻 Faster"))

    def test_an_android_line_may_name_a_computer(self):
        body = "What's new on Android: 🌐 Reach folders shared by a Windows PC"
        self.assertEqual("🌐 Reach folders shared by a Windows PC", line_for("android", TITLE, body))

    def test_none_and_no_line(self):
        self.assertIsNone(line_for("android", TITLE, "What's new: none"))
        self.assertIsNone(line_for("mac", TITLE, "What's new: None."))
        self.assertEqual("Moving a folder keeps its dates", line_for("android", TITLE, 'All have a "What\'s new", a link'))


if __name__ == "__main__":
    unittest.main()
