package com.bms.identity;

import com.bms.common.exception.IdentityProviderException;
import com.bms.support.AbstractIntegrationTest;
import com.bms.support.Api;
import com.bms.user.AppUserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import static com.bms.support.Refusals.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RegistrationIntegrationTest extends AbstractIntegrationTest {

    private static final String SIGN_UP = """
            {"email":"nina@example.com","firstName":"Nina","lastName":"Neu","password":"a-good-secret"}
            """;

    @Autowired
    private AppUserRepository users;

    @Test
    void anyoneCanSignUpAsAnOwnerWithoutAToken() throws Exception {
        given(keycloak.createUser(eq("nina@example.com"), eq("Nina"), eq("Neu"),
                eq("a-good-secret"), eq("owner"), eq(false))).willReturn("kc-nina");

        mockMvc.perform(post(Api.path("/auth/register")).contentType(MediaType.APPLICATION_JSON).content(SIGN_UP))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("nina@example.com"))
                .andExpect(jsonPath("$.name").value("Nina Neu"));

        // The local record exists straight away, so an owner can be given work
        // before they have signed in for the first time.
        assertThat(users.findByEmailIgnoreCase("nina@example.com")).isPresent();
        verify(keycloak).createUser(anyString(), anyString(), anyString(), anyString(), eq("owner"), eq(false));
    }

    @Test
    void signingUpTwiceWithTheSameEmailIsRejected() throws Exception {
        given(keycloak.createUser(anyString(), anyString(), anyString(), anyString(), eq("owner"), eq(false)))
                .willReturn("kc-nina");
        mockMvc.perform(post(Api.path("/auth/register")).contentType(MediaType.APPLICATION_JSON).content(SIGN_UP))
                .andExpect(status().isCreated());

        assertRefused(mockMvc.perform(post(Api.path("/auth/register")).contentType(MediaType.APPLICATION_JSON)
                        .content(SIGN_UP)), HttpStatus.UNPROCESSABLE_CONTENT, "account_exists")
                .andExpect(jsonPath("$.error.email").value("nina@example.com"));
    }

    @Test
    void aShortPasswordIsRejectedBeforeKeycloakIsCalled() throws Exception {
        assertRefused(mockMvc.perform(post(Api.path("/auth/register")).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"nina@example.com","firstName":"Nina","lastName":"Neu","password":"short"}
                                """)), HttpStatus.UNPROCESSABLE_CONTENT, "validation_error")
                .andExpect(jsonPath("$.error.fields[*].loc[1]").value(hasItem("password")));
    }

    /** The realm asks for twelve characters; eleven are refused here, before Keycloak. */
    @Test
    void elevenCharactersAreOneTooFew() throws Exception {
        assertRefused(mockMvc.perform(post(Api.path("/auth/register")).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"nina@example.com","firstName":"Nina","lastName":"Neu","password":"elevenchars"}
                                """)), HttpStatus.UNPROCESSABLE_CONTENT, "validation_error")
                .andExpect(jsonPath("$.error.fields[*].loc[1]").value(hasItem("password")));
        verifyNoInteractions(keycloak);
    }

    /** The email is the username too, and the realm refuses a password equal to either. */
    @Test
    void thePasswordCannotBeTheEmail() throws Exception {
        assertRefused(mockMvc.perform(post(Api.path("/auth/register")).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"nina@example.com","firstName":"Nina","lastName":"Neu",
                                 "password":"Nina@Example.com"}
                                """)), HttpStatus.UNPROCESSABLE_CONTENT, "validation_error")
                .andExpect(jsonPath("$.error.fields[*].loc[1]").value(hasItem("passwordNotTheEmail")));
        verifyNoInteractions(keycloak);
    }

    /** Refused here, rather than by the database after Keycloak had made the account. */
    @Test
    void anOverlongNameIsRejectedBeforeKeycloakIsCalled() throws Exception {
        String name = "N".repeat(256);
        assertRefused(mockMvc.perform(post(Api.path("/auth/register")).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"nina@example.com","firstName":"%s","lastName":"Neu","password":"a-good-secret"}
                                """.formatted(name))), HttpStatus.UNPROCESSABLE_CONTENT, "validation_error")
                .andExpect(jsonPath("$.error.fields[*].loc[1]").value(hasItem("firstName")));
        verifyNoInteractions(keycloak);
    }

    /**
     * A Keycloak that will not talk to us is a server side fault. Reporting it
     * as a 401 made a configuration problem look like an authentication one.
     */
    @Test
    void aKeycloakFailureIsReportedAsABadGatewayRatherThanUnauthorized() throws Exception {
        given(keycloak.createUser(anyString(), anyString(), anyString(), anyString(), eq("owner"), eq(false)))
                .willThrow(new IdentityProviderException("the bms-backend client is missing"));

        assertRefused(mockMvc.perform(post(Api.path("/auth/register")).contentType(MediaType.APPLICATION_JSON).content(SIGN_UP)),
                HttpStatus.BAD_GATEWAY, "identity_provider_unavailable");

        assertThat(users.findByEmailIgnoreCase("nina@example.com")).isEmpty();
    }

    /** Everything else still needs a token; registration is the single exception. */
    @Test
    void theRestOfTheApiStaysClosedToAnonymousCallers() throws Exception {
        assertRefused(mockMvc.perform(get(Api.path("/me"))), HttpStatus.UNAUTHORIZED, "not_signed_in");
    }
}
