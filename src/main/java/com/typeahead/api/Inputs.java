package com.typeahead.api;

import java.util.Locale;

public final class Inputs {

    public static String normalize(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }

    private Inputs() {
    }
}
