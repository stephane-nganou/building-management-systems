package com.bms.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Where the API is served: {@code /api/{version}}, the version a setting
 * ({@code BMS_API_VERSION}, {@code v1} by default). The one place the backend
 * writes the prefix down, so moving to a new version changes no code.
 *
 * <p>Controllers get the prefix from {@link WebConfig}; what is not a
 * controller (the sign in flow's filters, the interceptors' patterns) builds
 * its paths here.
 */
@ConfigurationProperties(prefix = "bms.api")
public record ApiVersion(String version) {

    /** {@code /api/v1}. */
    public String prefix() {
        return "/api/" + version;
    }

    /** {@code path("/me")} is {@code /api/v1/me}. */
    public String path(String path) {
        return prefix() + path;
    }
}
