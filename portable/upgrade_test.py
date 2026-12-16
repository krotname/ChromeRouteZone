"""Test a side-by-side upgrade using the published 1.0.0 distribution."""
from hashlib import sha256
import json
import os
from pathlib import Path
from shutil import unpack_archive, copyfileobj
from subprocess import run
import tempfile
from urllib.request import urlopen

HASH = {
    "darwin-arm64": "f893a7ffc1f8b5ee311e068a7ee50e9b8fec09098bd7e215777fa9fe39dbfd7c",
    "linux-x64": "d85c70cc68a3fa91b6f893e01838af6da15005b9a0f4117c5a69276869996e2c",
    "win32-x64": "6f706c7a93db62ff59e0ed5cf4505079e8cdc992b608ca6016e118f0b98f466c",
}
meta = json.loads(Path("build/platform.json").read_text())
target = "{platform}-{arch}".format(**meta)
windows = os.name == "nt"
suffix = target + (".zip" if windows else ".tar.gz")
name = "SplitTimeZone-cli-1.0.0-" + suffix
url = "https://github.com/krotname/SplitTimeZone/releases/download/cli-v1.0.0/" + name
env = {**os.environ, "PATH": os.environ["SystemRoot"] + "\\System32" if windows else "/usr/bin:/bin"}
with tempfile.TemporaryDirectory(prefix="Split время ") as tmp:
    root = Path(tmp)
    old = root / name
    with urlopen(url, timeout=45) as response, old.open("wb") as f:
        copyfileobj(response, f)
    if sha256(old.read_bytes()).hexdigest() != HASH[target]:
        raise RuntimeError("incorrect release checksum")
    profile = root / "Профиль пользователя.json"
    data = Path("portable/rules.example.json").read_bytes()
    profile.write_bytes(data)
    for version in ("1.0.0", meta["version"]):
        current = root / version
        archive = old if version == "1.0.0" else Path("build/dist") / f"SplitTimeZone-cli-{version}-{suffix}"
        unpack_archive(archive, current)
        launcher = current / ("splittimezone.cmd" if windows else "splittimezone")

        def invoke(*args, code=0):
            result = run([str(launcher), *args], cwd=root, env=env, timeout=20,
                         capture_output=True, encoding="utf-8")
            assert result.returncode == code, (result.stdout, result.stderr)
            return result.stdout.strip()

        assert invoke("--version") == version
        assert json.loads(invoke("check", str(profile), "--json"))["reason"] == "valid"
        assert json.loads(invoke("explain", str(profile), "web.example.org", "--json", code=3))["zone"] == "SYSTEM"
        assert json.loads(invoke("check", "missing.json", "--json", code=2))["reason"] == "invalid_config"
        if version != "1.0.0":
            source = root / "Домены.txt"
            source.write_text("bücher.example\n", encoding="utf-8")
            assert json.loads(invoke("migrate", str(source)))["rules"][0]["domain"] == "xn--bcher-kva.example"
        assert profile.read_bytes() == data
        print(target, version, "launch OK, external profile preserved")
