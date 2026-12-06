package com.bms.support;

/** The URL of an API route in a test, so no test writes the prefix down. */
public final class Api {

    private Api() {
    }

    /** {@code path("/buildings")} is where the application serves {@code /buildings}. */
    public static String path(String path) {
        return "/api" + path;
    }
}
