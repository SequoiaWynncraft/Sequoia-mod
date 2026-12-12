package com.seqwawa.seq.model;

import java.util.Locale;

public record RaidBuild(String key, String label, int position) {

    public RaidBuild {
        key = normalizeKey(key);
        label = label == null || label.isBlank() ? prettify(key) : label.trim();
    }

    public static RaidBuild of(String key, String label) {
        return new RaidBuild(key, label, 0);
    }

    public String displayName() {
        return label;
    }

    public boolean isValid() {
        return !key.isEmpty();
    }

    public boolean matches(String otherKey) {
        return otherKey != null && key.equals(normalizeKey(otherKey));
    }

    public static String normalizeKey(String key) {
        return key == null ? "" : key.trim().toUpperCase(Locale.ROOT);
    }

    private static String prettify(String key) {
        if (key.isEmpty()) {
            return "";
        }
        return key.charAt(0) + key.substring(1).toLowerCase(Locale.ROOT);
    }
}
