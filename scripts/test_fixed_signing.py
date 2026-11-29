import base64
import importlib.util
import os
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location("fixed_signing", Path(__file__).with_name("fixed-signing.py"))
signing = importlib.util.module_from_spec(spec)
spec.loader.exec_module(signing)


class FixedSigningTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.fixture = tempfile.TemporaryDirectory()
        cls.key = Path(cls.fixture.name) / "fixture.keystore"
        subprocess.run([
            "keytool", "-genkeypair", "-keystore", str(cls.key), "-storepass", "android",
            "-keypass", "android", "-alias", "androiddebugkey", "-keyalg", "RSA",
            "-keysize", "2048", "-validity", "1", "-dname", "CN=Signing Test", "-noprompt",
        ], check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        cls.secret = base64.b64encode(cls.key.read_bytes()).decode()
        cls.pin = Path(cls.fixture.name) / "fixture.sha1"
        cls.pin.write_text(signing.keystore_fingerprint(cls.key))

    @classmethod
    def tearDownClass(cls):
        cls.fixture.cleanup()

    def test_missing_key_never_generates_a_replacement(self):
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaises(signing.SigningError):
                signing.restore("", directory, Path(directory) / "env")
            self.assertEqual([], list(Path(directory).iterdir()))

    def test_wrong_certificate_is_deleted_and_never_exported_to_gradle(self):
        with tempfile.TemporaryDirectory() as directory:
            wrong_pin = Path(directory) / "pin"
            wrong_pin.write_text("00" * 20)
            env = Path(directory) / "env"
            with patch.object(signing, "PIN_FILE", wrong_pin), self.assertRaises(signing.SigningError):
                signing.restore(self.secret, directory, env)
            self.assertFalse(env.exists())
            self.assertEqual([], list(Path(directory).glob("*.keystore")))

    def test_repeated_restores_preserve_the_exact_key_and_fingerprint(self):
        with tempfile.TemporaryDirectory() as directory, patch.object(signing, "PIN_FILE", self.pin), patch("builtins.print"):
            env = Path(directory) / "env"
            first = signing.restore(self.secret, directory, env)
            second = signing.restore(self.secret, directory, env)
            self.assertEqual(self.key.read_bytes(), first.read_bytes())
            self.assertEqual(first.read_bytes(), second.read_bytes())
            self.assertEqual(signing.keystore_fingerprint(first), signing.keystore_fingerprint(second))
            self.assertEqual(0o600, os.stat(first).st_mode & 0o777)
            self.assertEqual(2, len(env.read_text().splitlines()))

    def test_invalid_base64_is_rejected_without_writing_files(self):
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaises(signing.SigningError):
                signing.restore("invalid!!!", directory, Path(directory) / "env")
            self.assertEqual([], list(Path(directory).iterdir()))


if __name__ == "__main__":
    unittest.main()
