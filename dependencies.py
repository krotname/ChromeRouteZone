"""Pinned Android artifacts. Only packaged bytecode and the expected JNI libraries are used."""
from hashlib import sha256
from adb_patch import prepare_adb
from pathlib import Path
from time import sleep
from urllib.error import HTTPError
from urllib.request import urlopen
from zipfile import ZipFile

ARTIFACTS = {
    "AdbConnection.java": (
        "https://raw.githubusercontent.com/MuntashirAkon/libadb-android/3.1.1/"
        "libadb/src/main/java/io/github/muntashirakon/adb/AdbConnection.java",
        "fca1c2a93a044153c9c9ffd0047f8d9d83c8b656f7b88555b5b1758278e64bb1"),
    "adb.aar": (
        "https://jitpack.io/com/github/MuntashirAkon/libadb-android/3.1.1/libadb-android-3.1.1.aar",
        "e6fcb495a20a507ca4a125afc9c554e838a84b3a15fbcc29f7deafd0f88bbb58"),
    "spake.aar": (
        "https://jitpack.io/com/github/MuntashirAkon/spake2-java/spake2-android/2.2.1/spake2-android-2.2.1.aar",
        "8798fb6c04b5d53a6307ed9481e9afe563227abd4e8b9e917c8514fa850071bb"),
    "tls.aar": (
        "https://repo.maven.apache.org/maven2/org/conscrypt/conscrypt-android/2.5.3/conscrypt-android-2.5.3.aar",
        "551ae4e301c571760d1791e647db6ed1dcb10d34dcae7aa12b67f220f2ce98d1"),
    "bc.jar": (
        "https://repo.maven.apache.org/maven2/org/bouncycastle/bcprov-jdk15to18/1.81/bcprov-jdk15to18-1.81.jar",
        "0ef9c4d9536719aaa1c92a7c694d87981fa9d4d64dd9479cc322a08aebbc651e"),
}


def download(name, url):
    """Honor numeric Retry-After within a bounded CI budget."""
    for delay in (5, 15, 30, None):
        try:
            with urlopen(url, timeout=90) as response:
                return response.read(32 * 1024 * 1024)
        except HTTPError as error:
            error.close()
            if error.code != 429 or delay is None:
                raise
            retry = error.headers.get("Retry-After")
            if retry is not None:
                if not retry.isdecimal() or int(retry) > 60:
                    raise
                delay = max(delay, int(retry))
            print(f"HTTP 429 downloading {name}, retrying in {delay}s", flush=True)
            sleep(delay)


def dependencies(work, out):
    cache = out / "deps"
    cache.mkdir(exist_ok=True)
    jars, libraries = [], {}
    for name, (url, digest) in ARTIFACTS.items():
        file = cache / name
        if not file.exists():
            data = download(name, url)
            if sha256(data).hexdigest() != digest:
                raise ValueError(f"Unexpected download for {name}")
            file.write_bytes(data)
        if sha256(file.read_bytes()).hexdigest() != digest:
            raise ValueError(f"Corrupt archive {file}")
        if name.endswith(".java"):
            continue
        if name.endswith(".jar"):
            jars.append(file)
            continue
        with ZipFile(file) as aar:
            jar = work / (file.stem + ".jar")
            if name == "adb.aar":
                prepare_adb(work, aar.read("classes.jar"), (cache / "AdbConnection.java").read_text("utf-8"))
            else:
                jar.write_bytes(aar.read("classes.jar"))
            jars.append(jar)
            for path in aar.namelist():
                if path.startswith("jni/") and path.endswith(".so"):
                    _, abi, lib = path.split("/")
                    if abi not in ("arm64-v8a", "armeabi-v7a", "x86", "x86_64"):
                        raise ValueError(abi)
                    libraries[f"lib/{abi}/{lib}"] = aar.read(path)
    return jars, libraries
