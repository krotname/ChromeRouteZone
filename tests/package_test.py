"""Protect the boundary between the public package and private device settings."""
from zipfile import ZipFile
from xml.etree import ElementTree

# Samsung PhoneWindow needs a decor view before querying the bar controller.
with open("src/MainActivity.java", encoding="utf-8") as source:
    activity = source.read()
assert activity.index("setContentView(") < activity.index(".getInsetsController("), "install content before requesting system bars"

manifest = ElementTree.parse("AndroidManifest.xml").getroot()
a = "{http://schemas.android.com/apk/res/android}"
app = manifest.find("application")
assert manifest.get("package") == "io.github.krotname.splittimezone"
assert manifest.get(a+"versionName") == "2.2.0"
assert manifest.get(a+"versionCode") == "7"
assert {p.get(a+"name") for p in manifest.findall("uses-permission")} == {
    "android.permission." + s for s in ("ACCESS_NETWORK_STATE", "INTERNET", "FOREGROUND_SERVICE",
                                        "FOREGROUND_SERVICE_SPECIAL_USE", "POST_NOTIFICATIONS")}
service, = app.findall("service")
assert service.get(a+"exported") == "false" and service.get(a+"name") == ".WirelessService"
assert not app.findall("receiver") and not app.findall("provider") and not app.findall("activity-alias")
assert app.get(a+"debuggable", "false") == "false"
assert not service.findall("intent-filter")
screen, = app.findall("activity")
assert app.get(a+"resizeableActivity") == "true" and not screen.get(a+"screenOrientation")
assert screen.get(a+"windowSoftInputMode") == "adjustResize"
assert app.get(a+"allowBackup") == "false" and app.get(a+"usesCleartextTraffic") == "false"
assert app.get(a+"localeConfig") == "@xml/locales_config"
assert {item.get(a+"name") for item in ElementTree.parse("res/xml/locales_config.xml").getroot()} == {"ru","en"}
with ZipFile("build/SplitTimeZone-unsigned.apk") as apk:
    assert apk.testzip() is None
    jni = {f"lib/{abi}/lib{lib}.so" for abi in ("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
           for lib in ("conscrypt_jni", "spake2")}
    notices = {f"assets/notices/{name}.txt" for name in
               ("Apache-2.0", "adb-bsd", "adb-mit", "GPL-3.0", "spake", "spake-c", "conscrypt",
                "conscrypt-license", "harmony", "netty", "bouncycastle", "sources")}
    assert len(set(apk.namelist())) == len(apk.namelist())
    assert set(apk.namelist()) == jni | notices | {
        "AndroidManifest.xml", "classes.dex", "res/drawable/icon.xml",
        "res/xml/locales_config.xml", "resources.arsc", "assets/boot.sh", "assets/control.sh"
    }
    assert b"@PIN@" in apk.read("assets/boot.sh")
    assert b"Emulation.setTimezoneOverride" in apk.read("classes.dex")
print("Public package checks passed")
