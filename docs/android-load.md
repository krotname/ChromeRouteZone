# Android scheduler load test

Run this test on a development phone with authorized ADB and the corresponding APK installed in user 0. The harness runs as shell in a separate process. It replaces the Chrome transport with in-memory HTTP and WebSocket peers and uses a single temporary domain rule. It never changes the live policy or the system time zone. It does not open Chrome, use a public service or simulate battery drain.

Use JDK 21, Android SDK 36 and a fresh temporary build directory. The example uses a POSIX shell and an explicit device serial in `ANDROID_SERIAL`.

```sh
set -eu
: "${ANDROID_SERIAL:?select one authorized test phone}"
build=$(mktemp -d)
mkdir "$build/prod" "$build/test"
android="$ANDROID_HOME/platforms/android-36/android.jar"
javac --release 17 -encoding UTF-8 -cp "$android" -d "$build/prod" \
    src/Chrome.java src/Zone.java src/Exit.java src/Events.java src/Gate.java \
    src/Route.java src/RoutePolicy.java src/Domains.java
javac --release 17 -cp "$android:$build/prod" -d "$build/test" tests/AndroidLoadTest.java
"$ANDROID_HOME/build-tools/36.0.0/d8" --min-api 34 --lib "$android" \
    --classpath "$build/prod" --output "$build" "$build/test/io/github/krotname/splittimezone/"*.class
app=io.github.krotname.splittimezone
apk=$(adb shell pm path --user 0 "$app" | sed -n '1s/^package://p' | tr -d '\r')
test -n "$apk"
dir=$(adb shell mktemp -d /data/local/tmp/stz.XXXXXXXX | tr -d '\r')
case "$dir" in /data/local/tmp/stz.????????) ;; *) exit 1 ;; esac
trap 'adb shell "rm -f $dir/classes.dex $dir/domains && rmdir $dir"' EXIT
adb push "$build/classes.dex" "$dir/classes.dex"
adb shell "chmod 400 $dir/classes.dex && echo example.org > $dir/domains && \
    CLASSPATH=$dir/classes.dex:$apk app_process /system/bin $app.AndroidLoadTest $dir"
```

Three blocked workers and 512 new tabs reproduce a backlog. At most 12 tasks may wait in the fast queue. The harness then drops the burst and alternates 128 destinations for 40 rounds. It checks all 5,120 decisions, a change from New York to Los Angeles, a failed upgrade, a network transition, invalid targets, expired data and cleanup. Expect `staleRetries=0`, `PASS` and `live=0`. Time and peak concurrent peers depend on the phone. Check a real page in Chrome separately.
