# Build and test

Use JDK 21, Python 3.10+ and Android SDK Platform 36 with Build Tools 36.0.0. Set JAVA_HOME and ANDROID_HOME. No Gradle daemon, downloaded libraries or signing credentials are needed for tests.

```sh
sdkmanager "platforms;android-36" "build-tools;36.0.0"
python3 build.py
python3 tests/package_test.py
```

The output is `build/RouteZone-unsigned.apk`. Sign a development build with your own Android key and [apksigner](https://developer.android.com/tools/apksigner) before installing on a test device. Development builds cannot update official installs. Check official releases with `apksigner verify --verbose --print-certs RouteZone-1.0.0.apk`.

Release certificate SHA-256

```text
e2aa06241b0b19067ca4c1081d6471e07469531fec6c586634e7527ae37bb6ee
```

## Testing changes

Use a device and network you control. Test a selected domain and a direct domain in the same tab. Verify Android keeps its zone. Check that the local worker's cycle and request counters stop outside home and with Chrome backgrounded. Reopen Chrome, return home and disable startup. Confirm that all readers stop when disabled.

Keep changes focused, add a regression test and describe device coverage in the pull request. Omit browsing history, identifiers, private rules and credentials from examples and issue reports. Contributions use the [MIT license](LICENSE).
