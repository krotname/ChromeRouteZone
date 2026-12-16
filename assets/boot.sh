#!/system/bin/sh
# Installed by the owner in Magisk service.d. The worker itself runs as shell.
set -eu
[ "$(id -u)" = 0 ] || exit 1
d=/data/local/splittimezone
[ "$(stat -c %u:%a "$d")" = 0:750 ] || exit 1
while [ "$(getprop sys.boot_completed)" != 1 ]; do
    old=$(getprop sys.boot_completed)
    [ "$old" = 1 ] || resetprop -w sys.boot_completed "$old" >/dev/null
done
apk=$(cmd package path --user 0 io.github.krotname.splittimezone | sed -n 's/^package:\(\/data\/app\/[a-zA-Z0-9_.~=/+-]*\/base.apk\)$/\1/p')
[ -f "$apk" ] || exit 1
[ "$(sha256sum "$apk" | cut -d ' ' -f1)" = "@PIN@" ] || exit 1
uid=$(cmd package list packages -U --user 0 com.android.chrome | sed -n 's/^package:com\.android\.chrome uid:\([0-9]*\)$/\1/p')
case "$uid" in ''|*[!0-9]*) exit 1 ;; esac
[ "$uid" -ge 10000 ] && [ "$uid" -lt 100000 ] || exit 1
[ "$(stat -c %u:%a "$d/home")" = 0:440 ] || exit 1
[ "$(stat -c %u:%a "$d/state")" = 2000:700 ] || exit 1
exec su -g 2000 -G 3003 -G 3009 2000 -c "umask 077; cd $d; export CLASSPATH='$apk'; /system/bin/setsid /system/bin/nohup /system/bin/app_process /system/bin --nice-name=splittimezone.worker io.github.krotname.splittimezone.Zone $uid $d </dev/null >$d/state/worker.log 2>&1 &"
