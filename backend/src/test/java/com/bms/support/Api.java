package com.bms.support;

import com.bms.config.ApiVersion;

/**
 * The URL of an API route in a test, so no test writes the prefix down. The
 * suites run on the default version, {@code bms.api.version} in
 * {@code application.yml}.
 */
public final class Api {

    private static final ApiVersion DEFAULT = new ApiVersion("v1");

    private Api() {
    }

    /** {@code path("/buildings")} is where the application serves {@code /buildings}. */
    public static String path(String path) {
        return DEFAULT.path(path);
    }
}
