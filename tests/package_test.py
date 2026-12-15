"""Protect the boundary between the public package and private device settings."""
from zipfile import ZipFile
from xml.etree import ElementTree

manifest = ElementTree.parse("AndroidManifest.xml")
assert not manifest.findall("uses-permission")
assert not manifest.findall("application/service")
with ZipFile("build/RouteZone-unsigned.apk") as apk:
    assert apk.testzip() is None
    assert set(apk.namelist()) == {
        "AndroidManifest.xml", "classes.dex", "res/drawable/icon.xml",
        "resources.arsc", "assets/boot.sh", "assets/control.sh"
    }
    assert b"@PIN@" in apk.read("assets/boot.sh")
    assert b"Emulation.setTimezoneOverride" in apk.read("classes.dex")
print("Public package checks passed")
