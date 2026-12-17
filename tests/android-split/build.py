"""Build two disposable, same-signer Android lab packages with JDK 21 / SDK 36."""
import os
from pathlib import Path
import secrets
import subprocess
from tempfile import TemporaryDirectory
from zipfile import ZipFile

root = Path(__file__).resolve().parent
android = Path(os.environ["ANDROID_HOME"])
platform = android / "platforms/android-36/android.jar"
tools = android / "build-tools/36.0.0"
jdk = Path(os.environ["JAVA_HOME"]) / "bin"
out = root.parents[1] / "build/android-split"
out.mkdir(parents=True, exist_ok=True)
policy = root.parents[1] / "src/RoutePolicy.java"
env = dict(os.environ, LAB_PASS=secrets.token_hex(24))


def run(program, *args):
    exe = str(program) + (".exe" if os.name == "nt" else "")
    subprocess.run([exe, *map(str, args)], check=True, env=env, cwd=root)


with TemporaryDirectory() as folder:
    work = Path(folder)
    key = work / "lab.p12"
    run(jdk / "keytool", "-genkeypair", "-alias", "fixture", "-keyalg", "EC",
        "-groupname", "secp256r1", "-dname", "CN=Local test fixture", "-validity", "2",
        "-keystore", key, "-storepass:env", "LAB_PASS", "-keypass:env", "LAB_PASS")
    for package in ("Page", "Probe"):
        classes = work / package
        classes.mkdir()
        sources = ["Page.java"]
        if package == "Probe":
            sources += ["FixtureVpn.java", "Probe.java", policy]
        run(jdk / "javac", "--release", "17", "-encoding", "UTF-8",
            "-cp", platform, "-d", classes, *sources)
        run(jdk / "java", "-cp", tools / "lib/d8.jar", "com.android.tools.r8.D8",
            "--release", "--min-api", "34", "--lib", platform, "--output", classes,
            *sorted(classes.rglob("*.class")))
        raw, aligned = work / f"{package}.apk", work / f"{package}-aligned.apk"
        run(tools / "aapt2", "link", "-o", raw, "-I", platform, "--manifest", f"{package}.xml")
        with ZipFile(raw, "a") as apk:
            apk.write(classes / "classes.dex", "classes.dex")
        run(tools / "zipalign", "4", raw, aligned)
        target = out / raw.name
        signer = (jdk / "java", "-jar", tools / "lib/apksigner.jar")
        run(*signer, "sign", "--ks", key, "--ks-pass", "env:LAB_PASS", "--out", target, aligned)
        run(*signer, "verify", target)
        print(target.name, target.stat().st_size)
