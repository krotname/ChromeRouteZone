"""Build with the Android SDK and JDK 21. Never loads a signing key."""
import hashlib
import os
from pathlib import Path
import subprocess
import tempfile
from zipfile import ZipFile, ZIP_STORED, ZipInfo

ROOT = Path(__file__).resolve().parent
SDK = Path(os.environ["ANDROID_HOME"])
TOOLS = SDK / "build-tools" / "36.0.0"
ANDROID = SDK / "platforms" / "android-36" / "android.jar"
BIN = Path(os.environ["JAVA_HOME"]) / "bin"
OUT = ROOT / "build"
EXE = ".exe" if os.name == "nt" else ""


def run(executable, *args):
    subprocess.run([str(executable) + EXE, *map(str, args)], check=True, cwd=ROOT)


def build(work):
    classes = work / "classes"
    classes.mkdir()
    run(BIN / "javac", "--release", 17, "-encoding", "UTF-8", "-d", work,
        "src/Gate.java", "src/Domains.java", "tests/GateTest.java")
    run(BIN / "java", "-ea", "-cp", work, "io.github.krotname.routezone.GateTest")
    run(BIN / "javac", "--release", 17, "-encoding", "UTF-8", "-cp", ANDROID,
        "-d", classes, *sorted((ROOT / "src").glob("*.java")))
    run(BIN / "java", "-cp", TOOLS / "lib/d8.jar", "com.android.tools.r8.D8",
        "--release", "--min-api", 34, "--lib", ANDROID, "--output", work,
        *sorted(classes.rglob("*.class")))
    run(TOOLS / "aapt2", "compile", "--dir", "res", "-o", work / "res.zip")
    raw = work / "raw.apk"
    run(TOOLS / "aapt2", "link", "-o", raw, "-I", ANDROID, "--manifest",
        "AndroidManifest.xml", "-A", "assets", work / "res.zip")
    with ZipFile(raw, "a") as apk:
        apk.writestr(ZipInfo("classes.dex"), (work / "classes.dex").read_bytes(), ZIP_STORED)
    result = OUT / "RouteZone-unsigned.apk"
    run(TOOLS / "zipalign", "-f", "4", raw, result)
    run(TOOLS / "zipalign", "-c", "4", result)
    print(hashlib.sha256(result.read_bytes()).hexdigest(), result.name)


if __name__ == "__main__":
    OUT.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=OUT) as temp:
        build(Path(temp))
