#!/system/bin/sh
# Runs only on an explicit owner action. Configuration is never evaluated as code.
set -eu
umask 077
[ "$(id -u)" = 0 ] || exit 1
d=/data/local/splittimezone
hook=/data/adb/service.d/splittimezone.sh
worker() {
    for pid in $(pidof splittimezone.worker || true); do
        [ "$(stat -c %u "/proc/$pid")" = 2000 ] || continue
        [ "$(tr '\000' '\n' <"/proc/$pid/cmdline" | head -1)" = splittimezone.worker ] || continue
        echo "$pid"
    done
}
stop() {
    for pid in $(worker); do
        su -g 2000 2000 -c "kill -TERM $pid"
        i=0
        while [ -d "/proc/$pid" ] && [ "$i" -lt 30 ]; do
            sleep 0.1
            i=$((i+1))
        done
    done
    [ -z "$(worker)" ] || exit 5
    # A stale status must never be reported as the result of the next launch.
    su -g 2000 2000 -c "rm -f $d/state/state.json"
}
case "$1" in
    status)
        [ -f "$hook" ] || { echo disabled; exit; }
        [ -n "$(worker)" ] || { echo stopped; exit; }
        [ -s "$d/state/state.json" ] || { echo starting; exit; }
        exec su -g 2000 2000 -c "head -c 1024 $d/state/state.json"
        ;;
    disable)
        rm -f "$hook"
        stop
        exit
        ;;
    apply|resume) ;;
    *) exit 1 ;;
esac
[ -d /data/adb/service.d ] || exit 2
apk=$(cmd package path --user 0 io.github.krotname.splittimezone | sed -n 's/^package:\(\/data\/app\/[a-zA-Z0-9_.~=/+-]*\/base.apk\)$/\1/p')
[ -f "$apk" ] || exit 2
pin=$(sha256sum "$apk" | cut -d ' ' -f1)
if [ ! -e "$d" ]; then
    mkdir "$d"
    chown 0:2000 "$d"
    chmod 750 "$d"
fi
[ ! -L "$d" ] && [ "$(stat -c %u:%a "$d")" = 0:750 ] || exit 2
if [ ! -e "$d/state" ]; then
    mkdir "$d/state"
    chown 2000:2000 "$d/state"
    chmod 700 "$d/state"
fi
if [ "$1" = apply ]; then
    [ ! -f "$d/policy.bin" ] || { echo managed; exit 6; }
    gw=$(ip -4 route get 1.1.1.1 | sed -n 's/.* via \([0-9.]*\) dev wlan0 .*/\1/p')
    [ -n "$gw" ] || exit 3
    mac=$(ip -4 neigh show "$gw" dev wlan0 | sed -n 's/.*lladdr \([0-9a-f:]*\) .*/\1/p')
    [ "$(echo "$mac" | wc -c)" = 18 ] || exit 3
    printf '%s %s\n' "$gw" "$mac" >"$d/home.new"
    printf '%s' "$2" | base64 -d >"$d/domains.new"
    [ -s "$d/domains.new" ] || exit 4
    chown 0:2000 "$d/home.new" "$d/domains.new"
    chmod 440 "$d/home.new" "$d/domains.new"
else
    [ -f "$d/home" ] && { [ -f "$d/domains" ] || [ -f "$d/policy.bin" ]; } || exit 4
fi
unzip -p "$apk" assets/boot.sh >"$d/boot"
grep -q '@PIN@' "$d/boot" || exit 2
sed "s/@PIN@/$pin/g" "$d/boot" >"$d/next"
chmod 755 "$d/next"
stop
if [ "$1" = apply ]; then
    mv "$d/home.new" "$d/home"
    mv "$d/domains.new" "$d/domains"
fi
cat "$d/next" >"$hook"
chmod 755 "$hook"
sh "$hook"
