# Build and test

Use JDK 21, Python 3.10+ and Android SDK Platform 36 with Build Tools 36.0.0. Set JAVA_HOME and ANDROID_HOME. The first build downloads the pinned libraries from JitPack and Maven Central and the matching AdbConnection source from GitHub. The local patch in `adb_patch.py` prevents an early connection acknowledgement from being lost on loopback. See [third-party sources and licenses](assets/notices/sources.txt). The build verifies each SHA-256 and keeps the archives in the local build directory. No signing credentials are needed for tests.

```sh
sdkmanager "platforms;android-36" "build-tools;36.0.0"
python3 build.py
python3 tests/package_test.py
```

The output is `build/SplitTimeZone-unsigned.apk`. Sign a development build with your own Android key and [apksigner](https://developer.android.com/tools/apksigner) before installing on a test device. Development builds cannot update official installs. Check official releases with `apksigner verify --verbose --print-certs SplitTimeZone-2.0.0.apk`.

Release certificate SHA-256

```text
e2aa06241b0b19067ca4c1081d6471e07469531fec6c586634e7527ae37bb6ee
```

## Testing changes

Use a device and network you control. Test a selected domain and a direct domain in the same tab. Verify Android keeps its zone. Check that the local worker's cycle and request counters stop outside home and with Chrome backgrounded. Reopen Chrome, return home and disable startup. Confirm that all readers stop when disabled.

Keep changes focused, add a regression test and describe device coverage in the pull request. Omit browsing history, identifiers, private rules and credentials from examples and issue reports. Contributions use the [MIT license](LICENSE).
