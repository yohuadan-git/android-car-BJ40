import json
from pathlib import Path
import tempfile
import unittest

from context_limit import latest_window, update


class ContextLimitTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.log = Path(directory.name) / "session.jsonl"
        self.config = Path(directory.name) / "config.toml"
        self.config.write_text('model_auto_compact_token_limit = 100 # keep\nother = true\n')

    def append(self, kind, **payload):
        with self.log.open("a") as stream:
            print(json.dumps(dict(type=kind, payload=payload)), file=stream)

    def sample(self, window):
        self.append("event_msg", type="token_count", info={
            "model_context_window": window, "total_token_usage": {"total_tokens": 9999999}
        })

    def test_model_switch_and_resize(self):
        self.append("turn_context", model="large")
        self.sample(828400)
        self.assertEqual(update(self.config, latest_window(self.log, "large"), True), 579880)
        self.assertIsNone(latest_window(self.log, "small"))
        self.append("turn_context", model="small")
        self.assertIsNone(latest_window(self.log, "small"))
        self.sample(128001)
        update(self.config, latest_window(self.log, "small"), True)
        self.assertEqual(self.config.read_text(), 'model_auto_compact_token_limit = 89600 # keep\nother = true\n')
        self.sample(272000)
        self.assertEqual(latest_window(self.log, "small"), 272000)

    def test_missing_or_invalid_window(self):
        for value in (None, True, 0, -1, "1000"):
            self.sample(value)
            self.assertIsNone(latest_window(self.log))

    def test_no_churn_or_unrequested_changes(self):
        before = self.config.stat().st_ino
        update(self.config, 144, True)
        update(self.config, 99999, False)
        self.assertEqual(self.config.stat().st_ino, before)
        self.config.write_text("other = true\n")
        with self.assertRaises(ValueError):
            update(self.config, 99999, True)


if __name__ == "__main__":
    unittest.main()
