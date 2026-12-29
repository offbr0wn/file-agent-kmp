"""Checks when a version may go public. Run: python3 .github/scripts/release_to_everyone_test.py"""
import unittest
from datetime import datetime, timedelta, timezone

from release_to_everyone import PUBLISHED, why_wait

NOW = datetime(2026, 12, 29, 12, tzinfo=timezone.utc)
OLD = NOW - timedelta(hours=13)
IN_REVIEW = "RELEASE_LIFECYCLE_STATE_IN_REVIEW"


def play(code, state=PUBLISHED):
    return {"activeArtifacts": [{"versionCode": code}], "releaseLifecycleState": state}


class ReleaseToEveryoneTest(unittest.TestCase):
    def test_goes_public_after_testers_had_it(self):
        self.assertIsNone(why_wait([play(394)], [play(388)], [{"status": "completed"}], OLD, NOW))

    def test_waits_for_testers(self):
        self.assertIn("Testers", why_wait([play(394, IN_REVIEW), play(392)], [play(388)], [], OLD, NOW))
        self.assertIn("Testers", why_wait([], [play(388)], [], OLD, NOW))

    def test_waits_while_it_is_new(self):
        self.assertIn("hours old", why_wait([play(394)], [play(388)], [], NOW - timedelta(hours=11), NOW))

    def test_never_sends_the_same_or_an_older_version(self):
        self.assertIn("already", why_wait([play(394)], [play(394)], [], OLD, NOW))
        self.assertIn("already", why_wait([play(394)], [play(394, IN_REVIEW), play(388)], [], OLD, NOW))
        self.assertIn("already", why_wait([play(392)], [play(394)], [], OLD, NOW))

    def test_leaves_a_halted_release_to_a_person(self):
        for status in ("halted", "inProgress"):
            self.assertIn("a person", why_wait([play(394)], [play(388)], [{"status": status}], OLD, NOW))


if __name__ == "__main__":
    unittest.main()
