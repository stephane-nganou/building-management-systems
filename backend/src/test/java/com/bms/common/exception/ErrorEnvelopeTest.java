package com.bms.common.exception;

import java.util.UUID;

import com.bms.support.AbstractIntegrationTest;
import com.bms.support.Api;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static com.bms.support.Jwts.asAssistant;
import static com.bms.support.Jwts.asUser;
import static com.bms.support.Refusals.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

/**
 * Every refusal is {@code {"error": {"code", "message", ...extras}}}, whoever
 * raises it: our code, Spring MVC or Spring Security. One case of each. The 429
 * is in {@code RegistrationRateLimitIntegrationTest}, which needs a low limit.
 */
class ErrorEnvelopeTest extends AbstractIntegrationTest {

    private static final RequestPostProcessor OWNER = asUser("owner-envelope", "owner-envelope@example.com");
    private static final String SIGN_UP = """
            {"email":"nina@example.com","firstName":"Nina","lastName":"Neu","password":"a-good-secret"}
            """;

    @Test
    void aRefusalOfOursCarriesItsExtras() throws Exception {
        UUID missing = UUID.randomUUID();

        assertRefused(mockMvc.perform(get(Api.path("/buildings/") + missing).with(OWNER)),
                HttpStatus.NOT_FOUND, "building_not_found")
                .andExpect(jsonPath("$.error.message").value("Building not found"))
                .andExpect(jsonPath("$.error.id").value(missing.toString()));
    }

    @Test
    void anUnknownPathIsNotFound() throws Exception {
        assertRefused(mockMvc.perform(get(Api.path("/nothing-here")).with(OWNER)), HttpStatus.NOT_FOUND, "not_found");
    }

    @Test
    void aWrongMethodKeepsItsStatusAndItsAllowHeader() throws Exception {
        assertRefused(mockMvc.perform(delete(Api.path("/buildings")).with(OWNER)),
                HttpStatus.METHOD_NOT_ALLOWED, "method_not_allowed")
                .andExpect(header().exists(HttpHeaders.ALLOW));
    }

    @Test
    void anUnreadableBodyIsABadRequest() throws Exception {
        assertRefused(mockMvc.perform(post(Api.path("/buildings")).with(OWNER)
                        .contentType(MediaType.APPLICATION_JSON).content("{")),
                HttpStatus.BAD_REQUEST, "bad_request");
    }

    /** HMS's shape, so its client reads it unchanged: where, what, and which rule. */
    @Test
    void aBeanValidationFailureNamesItsFields() throws Exception {
        assertRefused(mockMvc.perform(post(Api.path("/buildings")).with(OWNER)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\" \",\"currency\":\"EUR\"}")),
                HttpStatus.UNPROCESSABLE_CONTENT, "validation_error")
                .andExpect(jsonPath("$.error.fields[0].loc", contains("body", "name")))
                .andExpect(jsonPath("$.error.fields[0].msg").isString())
                .andExpect(jsonPath("$.error.fields[0].type").value("NotBlank"));
    }

    @Test
    void aRequestWithNobodySignedInIsAnsweredWithABody() throws Exception {
        assertRefused(mockMvc.perform(get(Api.path("/buildings"))), HttpStatus.UNAUTHORIZED, "not_signed_in")
                .andExpect(header().exists(HttpHeaders.WWW_AUTHENTICATE));
    }

    @Test
    void aRouteTheRoleDoesNotReachIsForbidden() throws Exception {
        assertRefused(mockMvc.perform(get(Api.path("/assistants"))
                        .with(asAssistant("assistant-envelope", "assistant-envelope@example.com"))),
                HttpStatus.FORBIDDEN, "forbidden");
    }

    @Test
    void anUnusableIdentityProviderIsABadGateway() throws Exception {
        given(keycloak.createUser(anyString(), anyString(), anyString(), anyString(), anyString(), anyBoolean()))
                .willThrow(new IdentityProviderException("token endpoint answered 401"));

        String body = assertRefused(mockMvc.perform(post(Api.path("/auth/register"))
                        .contentType(MediaType.APPLICATION_JSON).content(SIGN_UP)),
                HttpStatus.BAD_GATEWAY, "identity_provider_unavailable")
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("token endpoint");
    }

    /** Logged with its trace; what it says stays on the server. */
    @Test
    void anUnexpectedFailureIsAnInternalErrorThatEchoesNothing() throws Exception {
        given(keycloak.createUser(anyString(), anyString(), anyString(), anyString(), anyString(), anyBoolean()))
                .willThrow(new IllegalStateException("the database password is hunter2"));

        String body = assertRefused(mockMvc.perform(post(Api.path("/auth/register"))
                        .contentType(MediaType.APPLICATION_JSON).content(SIGN_UP)),
                HttpStatus.INTERNAL_SERVER_ERROR, "internal_error")
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("hunter2");
    }
}
