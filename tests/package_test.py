"""Protect the boundary between the public package and private device settings."""
from zipfile import ZipFile
from xml.etree import ElementTree

manifest = ElementTree.parse("AndroidManifest.xml")
assert not manifest.findall("uses-permission")
assert not manifest.findall("application/service")
a = "{http://schemas.android.com/apk/res/android}"
app = manifest.find("application")
screen, = app.findall("activity")
assert app.get(a+"resizeableActivity") == "true" and not screen.get(a+"screenOrientation")
assert screen.get(a+"windowSoftInputMode") == "adjustResize"
assert app.get(a+"allowBackup") == "false" and app.get(a+"usesCleartextTraffic") == "false"
assert app.get(a+"localeConfig") == "@xml/locales_config"
assert {item.get(a+"name") for item in ElementTree.parse("res/xml/locales_config.xml").getroot()} == {"ru","en"}
with ZipFile("build/RouteZone-unsigned.apk") as apk:
    assert apk.testzip() is None
    assert set(apk.namelist()) == {
        "AndroidManifest.xml", "classes.dex", "res/drawable/icon.xml",
        "res/xml/locales_config.xml", "resources.arsc", "assets/boot.sh", "assets/control.sh"
    }
    assert b"@PIN@" in apk.read("assets/boot.sh")
    assert b"Emulation.setTimezoneOverride" in apk.read("classes.dex")
print("Public package checks passed")
