package io.github.krotname.splittimezone;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Input types accepted by the on-device wireless debugging client. */
final class WirelessRules {
    static final String LOOPBACK = "127.0.0.1";
    static int port(String text) {
        if (!text.matches("[1-9][0-9]{3,4}")) throw new IllegalArgumentException("port");
        int value = Integer.parseInt(text);
        if (value < 1024 || value > 65535) throw new IllegalArgumentException("port");
        return value;
    }

    static boolean code(String text) { return text.matches("[0-9]{6}"); }

    private static final Pattern NEIGHBOUR = Pattern.compile(
        "([0-9.]+) +dev +wlan0 +lladdr +([0-9a-f]{2}(?::[0-9a-f]{2}){5}) +(?:REACHABLE|STALE|DELAY|PROBE|PERMANENT)");
    static String fingerprint(String ip, String line) {
        Matcher m = NEIGHBOUR.matcher(line.trim());
        if (!m.matches() || !ip.equals(m.group(1)) || m.group(2).equals("00:00:00:00:00:00")) return "";
        return ip + " " + m.group(2);
    }

    static boolean matches(String saved, String actual) {
        return !saved.isEmpty() && saved.equals(actual);
    }
}
