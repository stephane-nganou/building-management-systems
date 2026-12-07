package com.bms.config;

import com.bms.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static com.bms.support.Jwts.asUser;
import static com.bms.support.Refusals.assertRefused;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Moving to the next version is a setting, not a code change (BM-35). */
@TestPropertySource(properties = "bms.api.version=v2")
class ApiVersionSettingIntegrationTest extends AbstractIntegrationTest {

    private static final ApiVersion V2 = new ApiVersion("v2");
    private static final RequestPostProcessor OWNER = asUser("owner-v2", "owner-v2@example.com");

    @Test
    void theApiMovesWithTheSetting() throws Exception {
        mockMvc.perform(get(V2.path("/me")).with(OWNER)).andExpect(status().isOk());
        assertRefused(mockMvc.perform(get(new ApiVersion("v1").path("/me")).with(OWNER)),
                HttpStatus.NOT_FOUND, "not_found");
    }

    @Test
    void theSignInFlowMovesWithIt() throws Exception {
        mockMvc.perform(get(V2.path("/auth/login/keycloak")))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", containsString(V2.path("/auth/callback/keycloak"))));
    }

    @Test
    void theRoleRulesMoveWithIt() throws Exception {
        assertRefused(mockMvc.perform(get(V2.path("/admin/accounts")).with(OWNER)), HttpStatus.FORBIDDEN, "forbidden");
    }
}
