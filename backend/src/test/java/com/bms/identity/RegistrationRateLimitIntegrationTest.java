package com.bms.identity;

import com.bms.support.AbstractIntegrationTest;
import com.bms.support.Api;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

import static com.bms.support.Refusals.assertRefused;
import static org.hamcrest.Matchers.matchesRegex;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Registration needs no account, so one client may only sign up so often. */
@TestPropertySource(properties = "bms.registration.max-per-hour=2")
class RegistrationRateLimitIntegrationTest extends AbstractIntegrationTest {

    private void signUp(String email, int expectedStatus) throws Exception {
        mockMvc.perform(post(Api.path("/auth/register")).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","firstName":"Nina","lastName":"Neu","password":"a-good-secret"}
                                """.formatted(email)))
                .andExpect(status().is(expectedStatus));
    }

    @Test
    void theThirdSignUpWithinTheHourIsRefused() throws Exception {
        given(keycloak.createUser(anyString(), anyString(), anyString(), anyString(), eq("owner"), eq(false)))
                .willReturn("kc-one", "kc-two");

        signUp("one@example.com", 201);
        signUp("two@example.com", 201);

        assertRefused(mockMvc.perform(post(Api.path("/auth/register")).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"three@example.com","firstName":"Nina","lastName":"Neu","password":"a-good-secret"}
                                """)), HttpStatus.TOO_MANY_REQUESTS, "registration_too_many")
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, matchesRegex("[1-9][0-9]*")));
    }
}
