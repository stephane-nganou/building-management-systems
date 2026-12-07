package com.bms.config;

import com.bms.support.AbstractIntegrationTest;
import com.bms.support.Api;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static com.bms.support.Jwts.asUser;
import static com.bms.support.Refusals.assertRefused;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The API is served under its version, and only the API (BM-35). */
class ApiVersionIntegrationTest extends AbstractIntegrationTest {

    private static final RequestPostProcessor OWNER = asUser("owner-v", "owner-v@example.com");

    @Test
    void theApiAnswersUnderItsVersion() throws Exception {
        mockMvc.perform(get(Api.path("/me")).with(OWNER)).andExpect(status().isOk());
    }

    @Test
    void theApiNoLongerAnswersWithoutIt() throws Exception {
        assertRefused(mockMvc.perform(get("/api/me").with(OWNER)), HttpStatus.NOT_FOUND, "not_found");
    }

    @Test
    void keycloakIsAskedToReturnUnderTheVersion() throws Exception {
        mockMvc.perform(get(Api.path("/auth/login/keycloak")))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", containsString(Api.path("/auth/callback/keycloak"))));
    }

    @Test
    void theApiDocumentationStaysWhereItWas() throws Exception {
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
        mockMvc.perform(get("/swagger-ui.html")).andExpect(status().is3xxRedirection());
    }
}
