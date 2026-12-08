package com.bms.config;

import java.util.List;

import com.bms.common.exception.ErrorCode;
import com.bms.common.exception.ErrorEnvelopeWriter;
import com.bms.metrics.ActivityRecorder;
import com.bms.user.CurrentUserService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.client.oidc.web.logout.OidcClientInitiatedLogoutSuccessHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationFailureHandler;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * One API, two ways to prove who you are.
 *
 * <p>A browser signs in through this service: it is sent to Keycloak, comes back
 * to the callback below, and is given a session cookie. No token ever reaches
 * the page, so an injected script has nothing to steal that would outlive the
 * tab. Any other client, a mobile application above all, presents its own access
 * token instead and reaches exactly the same endpoints. Both end up as an
 * authenticated principal carrying the same realm roles.
 *
 * <p>Nothing here ever redirects an unauthenticated caller. The entry point
 * answers 401 and the application decides what to do with it, because a 302
 * towards Keycloak is unreadable to a background request.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private final ApiVersion api;
    private final List<String> allowedOrigins;
    private final FrontendProperties frontend;

    /** Where the browser starts the flow: /api/v1/auth/login/keycloak. */
    private final String authorizationBaseUri;
    private final String callbackBaseUri;
    private final String logoutUri;
    private final String registerUri;

    public SecurityConfig(ApiVersion api, @Value("${bms.cors.allowed-origins}") List<String> allowedOrigins,
                          FrontendProperties frontend) {
        this.api = api;
        this.allowedOrigins = allowedOrigins;
        this.frontend = frontend;
        this.authorizationBaseUri = api.path("/auth/login");
        this.callbackBaseUri = api.path(KeycloakClientConfig.CALLBACK_PATH);
        this.logoutUri = api.path("/auth/logout");
        this.registerUri = api.path("/auth/register");
    }

    /**
     * What answers without a session. A path here that reaches a controller is
     * also named in {@code PublicRoutesTest.PUBLIC}, which fails otherwise.
     */
    private String[] publicPaths() {
        return new String[] {
                registerUri,
                authorizationBaseUri + "/**",
                callbackBaseUri + "/**",
                logoutUri,
                "/actuator/health/**",
                "/actuator/info",
                "/v3/api-docs/**",
                "/swagger-ui/**",
                "/swagger-ui.html"
        };
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, KeycloakJwtAuthenticationConverter converter,
                                            KeycloakAuthoritiesMapper authoritiesMapper,
                                            ClientRegistrationRepository clients,
                                            CurrentUserService currentUser,
                                            ActivityRecorder activity,
                                            ErrorEnvelopeWriter errorWriter) throws Exception {
        AuthenticationEntryPoint notSignedIn = notSignedIn(errorWriter);
        http
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfTokenRepository())
                        .csrfTokenRequestHandler(csrfTokenRequestHandler())
                        // A caller holding a bearer token brought its own credential
                        // rather than an ambient cookie, so no other site can make
                        // that request on its behalf. Any other Authorization
                        // header leaves the session cookie authenticating, so it
                        // excuses nothing. Registration is open to everyone and
                        // rides no session at all.
                        .ignoringRequestMatchers(SecurityConfig::carriesBearerToken)
                        .ignoringRequestMatchers(registerUri))
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers(publicPaths()).permitAll()
                        .requestMatchers(api.path("/admin/**")).hasRole("ADMIN")
                        // Only an owner manages assistants or starts a building of
                        // their own; assistants work inside an owner's buildings.
                        .requestMatchers(api.path("/assistants/**")).hasRole("OWNER")
                        .requestMatchers(HttpMethod.POST, api.path("/buildings")).hasRole("OWNER")
                        .anyRequest().authenticated())
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(notSignedIn)
                        .accessDeniedHandler((request, response, denied) ->
                                errorWriter.write(response, ErrorCode.FORBIDDEN)))
                .addFilterBefore(new LoginReturnPathFilter(authorizationBaseUri),
                        OAuth2AuthorizationRequestRedirectFilter.class)
                .oauth2Login(login -> login
                        .authorizationEndpoint(endpoint -> endpoint
                                .baseUri(authorizationBaseUri)
                                .authorizationRequestResolver(
                                        new LocalizedAuthorizationRequestResolver(clients, authorizationBaseUri)))
                        .redirectionEndpoint(endpoint -> endpoint.baseUri(
                                callbackBaseUri + "/*"))
                        .userInfoEndpoint(endpoint -> endpoint.userAuthoritiesMapper(authoritiesMapper))
                        .successHandler(new LoginSuccessHandler(frontend, currentUser, activity))
                        .failureHandler(new SimpleUrlAuthenticationFailureHandler(
                                frontend.homeUrl() + "?error=signin")))
                .logout(logout -> logout
                        // A GET, because ending a session at Keycloak is a browser
                        // navigation rather than a background call. Nothing is lost
                        // by a forged sign out beyond the annoyance of one.
                        .logoutRequestMatcher(PathPatternRequestMatcher.withDefaults()
                                .matcher(HttpMethod.GET, logoutUri))
                        .logoutSuccessHandler(logoutSuccessHandler(clients)))
                .oauth2ResourceServer(oauth2 -> oauth2
                        .authenticationEntryPoint(notSignedIn)
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(converter)));
        return http.build();
    }

    /**
     * A 401 with a body: the bearer entry point sets the status and its
     * {@code WWW-Authenticate} header, the envelope follows.
     */
    private static AuthenticationEntryPoint notSignedIn(ErrorEnvelopeWriter errorWriter) {
        BearerTokenAuthenticationEntryPoint bearer = new BearerTokenAuthenticationEntryPoint();
        return (request, response, failure) -> {
            bearer.commence(request, response, failure);
            errorWriter.write(response, ErrorCode.NOT_SIGNED_IN);
        };
    }

    /** The scheme is case insensitive, as the bearer token resolver reads it. */
    private static boolean carriesBearerToken(HttpServletRequest request) {
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        return authorization != null && authorization.regionMatches(true, 0, "Bearer ", 0, 7);
    }

    /** Ends the Keycloak session too, then returns the browser to the application. */
    private OidcClientInitiatedLogoutSuccessHandler logoutSuccessHandler(ClientRegistrationRepository clients) {
        OidcClientInitiatedLogoutSuccessHandler handler = new OidcClientInitiatedLogoutSuccessHandler(clients);
        handler.setPostLogoutRedirectUri(frontend.homeUrl());
        return handler;
    }

    /** Readable by the application's own scripts, which is how it gets into the header. */
    private CookieCsrfTokenRepository csrfTokenRepository() {
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookieCustomizer(cookie -> cookie.path("/"));
        return repository;
    }

    /**
     * The plain handler rather than the XOR encoding default. The encoded form
     * expects the token to be rendered into a server side template, and there is
     * none: the value has to survive a round trip through a cookie that a script
     * reads back unchanged.
     */
    private CsrfTokenRequestAttributeHandler csrfTokenRequestHandler() {
        CsrfTokenRequestAttributeHandler handler = new CsrfTokenRequestAttributeHandler();
        // Loads the token on every request, so the cookie is there before the
        // first write, instead of only once something has asked for it.
        handler.setCsrfRequestAttributeName(null);
        return handler;
    }

    /**
     * The application is served from the same origin as this API, so the browser
     * needs none of this. It is kept for other web clients the API may serve.
     */
    @Bean
    CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(allowedOrigins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setExposedHeaders(List.of("Content-Disposition"));
        config.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
