"""Package native artifacts and smoke-test two fresh extractions without system Node."""
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile

root = Path("build").resolve()
out = root / "dist"
out.mkdir(exist_ok=True)
meta = json.loads((root / "platform.json").read_text())
win = os.name == "nt"
name = "SplitTimeZone-cli-{version}-{platform}-{arch}".format(**meta)
archive = shutil.make_archive(str(out / name), "zip" if win else "gztar", root / "cli")
with tempfile.TemporaryDirectory(prefix="Split время ") as tmp:
    for folder in ("install", "update"):
        dest = Path(tmp) / folder
        shutil.unpack_archive(archive, dest)
        launcher = dest / ("splittimezone.cmd" if win else "splittimezone")
        env = {**os.environ, "PATH": os.environ["SystemRoot"] + "\\System32" if win else "/usr/bin:/bin"}
        def run(*args):
            return subprocess.check_output([str(launcher), *args], cwd=dest, env=env,
                                           text=True, timeout=15).strip()
        assert run("--version") == meta["version"]
        assert json.loads(run("check", "rules.example.json", "--json"))["reason"] == "valid"
        assert json.loads(run("explain", "rules.example.json", "web.example.org", "--snapshot",
                              "snapshot.example.json", "--json"))["zone"] == "America/New_York"
        print(folder, name, meta["node"], "OK")
if meta["platform"] == "linux":
    for browser in ("chrome", "firefox"):
        shutil.make_archive(str(out / ("SplitTimeZone-diagnostic-" + browser)), "zip", root / browser)
for path in sorted(out.iterdir()):
    if path.suffix in (".gz", ".zip"):
        with path.open("rb") as src:
            checksum = hashlib.sha256()
            for block in iter(lambda: src.read(1048576), b""):
                checksum.update(block)
            digest = checksum.hexdigest()
        (out / (path.name + ".sha256")).write_bytes(f"{digest}  {path.name}\n".encode())
