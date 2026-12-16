package io.github.krotname.splittimezone;

import java.util.*;

final class Domains {
    static List<String> parse(String text) {
        if (text.length() > 8192) throw new IllegalArgumentException("length");
        Set<String> names = new LinkedHashSet<>();
        for (String s : text.toLowerCase(Locale.ROOT).split("[\\s,]+")) {
            if (s.isEmpty()) continue;
            if (s.length() > 253 || !s.matches("(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z][a-z0-9-]{0,61}[a-z0-9]")
                || s.matches(".*\\.(local|lan|internal|localhost|home\\.arpa|invalid|test)"))
                throw new IllegalArgumentException("domain");
            names.add(s);
        }
        if (names.isEmpty()) throw new IllegalArgumentException("empty");
        return new ArrayList<>(names);
    }
}
