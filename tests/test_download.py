from hashlib import sha256
from io import BytesIO
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest import TestCase
from unittest.mock import call, patch
from urllib.error import HTTPError

from dependencies import dependencies, download


def refused(code=429, seconds=None):
    headers = {} if seconds is None else {"Retry-After": seconds}
    return HTTPError("https://example.org", code, "refused", headers, BytesIO())


@patch("dependencies.sleep")
@patch("dependencies.urlopen")
class DownloadTest(TestCase):
    def test_retry(self, get, wait):
        get.side_effect = [refused(seconds="11"), refused(), BytesIO(b"ok")]
        self.assertEqual(download("file", "url"), b"ok")
        self.assertEqual(wait.call_args_list, [call(11), call(15)])

    def test_fail_closed(self, get, wait):
        for err in (refused(403), refused(seconds="300"), refused(seconds="unknown")):
            get.side_effect = err
            with self.assertRaises(HTTPError):
                download("file", "url")
        wait.assert_not_called()

    def test_bounded(self, get, wait):
        get.side_effect = [refused() for _ in range(4)]
        with self.assertRaises(HTTPError):
            download("file", "url")
        self.assertEqual(wait.call_args_list, [call(5), call(15), call(30)])

    @patch("dependencies.ARTIFACTS", {"test.jar": ("url", sha256(b"ok").hexdigest())})
    def test_digest(self, get, wait):
        with TemporaryDirectory() as folder:
            path = Path(folder)
            cached = path / "deps" / "test.jar"
            get.side_effect = [refused(), BytesIO(b"bad")]
            with self.assertRaisesRegex(ValueError, "Unexpected download"):
                dependencies(path, path)
            self.assertFalse(cached.exists())
            cached.write_bytes(b"bad")
            with self.assertRaisesRegex(ValueError, "Corrupt archive"):
                dependencies(path, path)
            self.assertEqual(get.call_count, 2)
