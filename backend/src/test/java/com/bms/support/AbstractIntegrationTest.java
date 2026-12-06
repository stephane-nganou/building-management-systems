package com.bms.support;

import com.bms.identity.KeycloakAdminClient;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Boots the full application against a real Postgres, so the Flyway migrations
 * and the JPA mappings are validated on every run.
 *
 * <p>The container is a singleton started once per JVM rather than a JUnit
 * managed {@code @Container}: Spring caches the application context across test
 * classes, so a container torn down after the first class would leave later
 * classes pointing at a dead database. Ryuk removes it when the JVM exits.
 */
/**
 * Every request here comes from the same address, so the registration limit is
 * lifted for the suites at large; {@code RegistrationRateLimitIntegrationTest}
 * runs with a tight one of its own. No Keycloak is reached, so the development
 * client secret is allowed, and invoices are signed with a certificate made at
 * startup.
 */
@SpringBootTest(properties = {
        "bms.registration.max-per-hour=1000",
        "bms.keycloak.allow-default-secret=true",
        "bms.signing.allow-self-signed=true"})
@AutoConfigureMockMvc
public abstract class AbstractIntegrationTest {

    // postgres:18.7-alpine, the compose files' pin, which Dependabot cannot see
    // here: move it with docker-compose.yml. By digest alone, because
    // Testcontainers reads "postgres:tag@digest" as an image named
    // "postgres:tag" and refuses it as a substitute for postgres.
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
            "postgres@sha256:0115267ab5a509022df9319c77be365cef335adb71556c75f60f5360ee247e71");

    static {
        POSTGRES.start();
    }

    /** No Keycloak in tests: authentication is supplied directly by the jwt() post processor. */
    @MockitoBean
    private JwtDecoder jwtDecoder;

    /** Account creation is stubbed; the tests care about what we do with the result. */
    @MockitoBean
    protected KeycloakAdminClient keycloak;

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected TestData testData;

    @BeforeEach
    void resetDatabase() {
        testData.deleteAll();
    }
}
