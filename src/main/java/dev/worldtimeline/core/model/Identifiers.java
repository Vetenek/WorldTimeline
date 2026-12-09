package dev.worldtimeline.core.model;

import java.util.regex.Pattern;

public final class Identifiers {
    private static final Pattern RESOURCE_ID = Pattern.compile("[a-z0-9_.\\-]+:[a-z0-9_./\\-]+");

    private Identifiers() {
    }

    public static boolean isValid(String value) {
        return value != null && RESOURCE_ID.matcher(value).matches();
    }
}
