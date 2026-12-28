package com.speakerswitch;

import java.util.Locale;

final class RelayNames {
    private RelayNames() {}
    static String normalize(String name) {
        return name == null ? "" : name.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }
    static boolean matches(String expected, String... names) {
        String key = normalize(expected);
        if (key.isEmpty()) return false;
        for (String name : names) if (key.equals(normalize(name))) return true;
        return false;
    }
}
