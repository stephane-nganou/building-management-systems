package com.bms.config;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import com.bms.support.AbstractIntegrationTest;
import com.bms.support.Api;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpMethod;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * Every route asks who is calling, unless it is declared public here (BM-39).
 * The list is kept beside {@code SecurityConfig.publicPaths()}: a path permitted
 * there that reaches a controller fails this test until it is named below.
 */
class PublicRoutesTest extends AbstractIntegrationTest {

    /**
     * Routes a caller without a session may reach, as "METHOD pattern":
     * registration, and springdoc's description of the API. Signing in and out
     * are filters, and actuator has a mapping of its own, so neither is here.
     */
    private static final Set<String> PUBLIC = Set.of(
            "POST " + Api.path("/auth/register"),
            "GET /v3/api-docs",
            "GET /v3/api-docs/swagger-config",
            "GET /swagger-ui.html");

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mappings;

    /**
     * Each route is called with a forgery token, so only the missing session can
     * refuse it; a path variable is any id.
     */
    @Test
    void everyRouteButThePublicOnesAsksWhoIsCalling() throws Exception {
        List<String> answered = new ArrayList<>();
        for (String route : routes()) {
            if (PUBLIC.contains(route)) {
                continue;
            }
            String[] methodAndPattern = route.split(" ", 2);
            String url = methodAndPattern[1].replaceAll("\\{[^}]+}", UUID.randomUUID().toString());
            int status = mockMvc.perform(request(HttpMethod.valueOf(methodAndPattern[0]), url).with(csrf()))
                    .andReturn().getResponse().getStatus();
            if (status != 401) {
                answered.add(route + " answered " + status);
            }
        }

        assertThat(answered).isEmpty();
    }

    @Test
    void everyPublicRouteExists() {
        assertThat(routes()).containsAll(PUBLIC);
    }

    /** Every handler method's route; one mapped to no method in particular is called as a GET. */
    private Set<String> routes() {
        Set<String> routes = new TreeSet<>();
        for (RequestMappingInfo info : mappings.getHandlerMethods().keySet()) {
            Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
            for (String pattern : info.getPatternValues()) {
                if (methods.isEmpty()) {
                    routes.add("GET " + pattern);
                }
                methods.forEach(method -> routes.add(method.name() + " " + pattern));
            }
        }
        return routes;
    }
}
