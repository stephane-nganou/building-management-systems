package com.bms.common.paging;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.bms.access.Permission;
import com.bms.support.AbstractIntegrationTest;
import com.bms.support.Api;
import com.bms.support.ScenarioBuilder;
import com.bms.user.AppUser;
import com.bms.user.AppUserRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import static com.bms.support.Jwts.asUser;
import static com.bms.support.Refusals.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Every list is a page, {@code {items, total, limit, offset}}, in an order the
 * client chose from the names the list allows (BM-41).
 */
class PagingIntegrationTest extends AbstractIntegrationTest {

    private static final RequestPostProcessor OWNER = asUser("owner-paging", "owner-paging@example.com");

    @Autowired
    private ScenarioBuilder scenario;

    @Autowired
    private AppUserRepository users;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mappings;

    /** A route answering a bare collection would be a list without bound; only a fixed enum may. */
    @Test
    void noRouteAnswersAWholeList() {
        List<String> unbounded = mappings.getHandlerMethods().entrySet().stream()
                .filter(route -> route.getValue().getBeanType().getPackageName().startsWith("com.bms"))
                .filter(route -> unbounded(route.getValue().getReturnType().getParameterType()))
                .map(route -> route.getKey().toString())
                .toList();

        assertThat(unbounded).containsExactly("{GET [" + Api.path("/assistants/permissions") + "]}");
    }

    private static boolean unbounded(Class<?> type) {
        return type.isArray() || Collection.class.isAssignableFrom(type) || Page.class.isAssignableFrom(type);
    }

    @Test
    void aListIsAPageWithItsTotalLimitAndOffset() throws Exception {
        scenario.createBuilding(OWNER, "Alpha");

        mockMvc.perform(get(Api.path("/buildings")).with(OWNER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.limit").value(50))
                .andExpect(jsonPath("$.offset").value(0));
    }

    @Test
    void buildingsPageFromAnyOffsetInTheOrderAsked() throws Exception {
        for (String name : new String[] {"Delta", "Alpha", "Charlie", "Bravo"}) {
            scenario.createBuilding(OWNER, name);
        }

        mockMvc.perform(get(Api.path("/buildings")).param("limit", "2").param("offset", "1").with(OWNER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].name").value(contains("Bravo", "Charlie")))
                .andExpect(jsonPath("$.total").value(4))
                .andExpect(jsonPath("$.limit").value(2))
                .andExpect(jsonPath("$.offset").value(1));
        mockMvc.perform(get(Api.path("/buildings")).param("sort", "-name").param("limit", "2").with(OWNER))
                .andExpect(jsonPath("$.items[*].name").value(contains("Delta", "Charlie")));
    }

    @Test
    void apartmentsOfABuildingPageInTheOrderAsked() throws Exception {
        String building = scenario.createBuilding(OWNER, "Alpha");
        scenario.createApartment(OWNER, scenario.createBuilding(OWNER, "Elsewhere"), "0X", "100.00");
        scenario.createApartment(OWNER, building, "1A", "900.00");
        scenario.createApartment(OWNER, building, "1B", "700.00");
        scenario.createApartment(OWNER, building, "1C", "800.00");

        mockMvc.perform(get(Api.path("/apartments")).param("buildingId", building)
                        .param("sort", "-baseRent").param("limit", "2").param("offset", "1").with(OWNER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].label").value(contains("1C", "1B")))
                .andExpect(jsonPath("$.total").value(3));
        mockMvc.perform(get(Api.path("/apartments")).param("limit", "2").with(OWNER))
                .andExpect(jsonPath("$.items[*].label").value(contains("0X", "1A")))
                .andExpect(jsonPath("$.total").value(4));
    }

    @Test
    void tenantsPageInTheOrderAsked() throws Exception {
        String building = scenario.createBuilding(OWNER, "Alpha");
        String apartment = scenario.createApartment(OWNER, building, "1A", "900.00");
        scenario.createTenant(OWNER, scenario.createApartment(OWNER, building, "1B", "900.00"), "Adler");
        scenario.createTenant(OWNER, apartment, "Meier");

        mockMvc.perform(get(Api.path("/tenants")).param("limit", "1").param("offset", "1").with(OWNER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].lastName").value(contains("Meier")))
                .andExpect(jsonPath("$.total").value(2));
        mockMvc.perform(get(Api.path("/tenants")).param("sort", "-lastName").with(OWNER))
                .andExpect(jsonPath("$.items[*].lastName").value(contains("Meier", "Adler")));
        mockMvc.perform(get(Api.path("/tenants")).param("apartmentId", apartment).with(OWNER))
                .andExpect(jsonPath("$.items[*].lastName").value(contains("Meier")))
                .andExpect(jsonPath("$.total").value(1));
    }

    /** The phone reads a building's tenants in one request (BM-60). */
    @Test
    void tenantsOfABuildingPageInTheOrderAsked() throws Exception {
        String building = scenario.createBuilding(OWNER, "Alpha");
        scenario.createTenant(OWNER, scenario.createApartment(OWNER, building, "1A", "900.00"), "Meier");
        scenario.createTenant(OWNER, scenario.createApartment(OWNER, building, "1B", "900.00"), "Adler");
        String elsewhere = scenario.createBuilding(OWNER, "Elsewhere");
        scenario.createTenant(OWNER, scenario.createApartment(OWNER, elsewhere, "0X", "100.00"), "Berg");

        mockMvc.perform(get(Api.path("/tenants")).param("buildingId", building).with(OWNER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].lastName").value(contains("Adler", "Meier")))
                .andExpect(jsonPath("$.total").value(2));
    }

    @Test
    void expensesAreNewestFirstUnlessAnotherOrderIsAsked() throws Exception {
        String building = scenario.createBuilding(OWNER, "Alpha");
        scenario.createExpense(OWNER, building, "300.00", "2026-02-10");
        scenario.createExpense(OWNER, building, "100.00", "2026-02-12");
        scenario.createExpense(OWNER, building, "200.00", "2026-02-11");

        mockMvc.perform(get(Api.path("/expenses")).param("limit", "2").with(OWNER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].incurredOn").value(contains("2026-02-12", "2026-02-11")))
                .andExpect(jsonPath("$.total").value(3));
        mockMvc.perform(get(Api.path("/expenses")).param("sort", "-amount").param("offset", "1").with(OWNER))
                .andExpect(jsonPath("$.items[*].amount").value(contains(200.00, 100.00)));
    }

    @Test
    void expensesOnTheSameDaySpreadOverPagesWithoutRepeating() throws Exception {
        String building = scenario.createBuilding(OWNER, "Alpha");
        Set<String> created = new HashSet<>();
        for (int i = 0; i < 5; i++) {
            created.add(scenario.createExpense(OWNER, building, "100.00", "2026-02-10"));
        }

        List<String> seen = new ArrayList<>();
        for (int offset = 0; offset < 5; offset += 2) {
            String json = mockMvc.perform(get(Api.path("/expenses")).param("limit", "2")
                            .param("offset", String.valueOf(offset)).with(OWNER))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            seen.addAll(JsonPath.read(json, "$.items[*].id"));
        }

        assertThat(seen).containsExactlyInAnyOrderElementsOf(created);
    }

    @Test
    void invoicesAreNewestFirstUnlessAnotherOrderIsAsked() throws Exception {
        String apartment = scenario.createApartment(OWNER, scenario.createBuilding(OWNER, "Alpha"), "1A", "850.00");
        String tenant = scenario.createTenant(OWNER, apartment, "Meier");
        scenario.createRentInvoice(OWNER, tenant, "2026-02-01");
        scenario.createRentInvoice(OWNER, tenant, "2026-02-10");

        mockMvc.perform(get(Api.path("/invoices")).param("limit", "1").param("offset", "1").with(OWNER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].issueDate").value(contains("2026-02-01")))
                .andExpect(jsonPath("$.total").value(2));
        mockMvc.perform(get(Api.path("/invoices")).param("sort", "issueDate").with(OWNER))
                .andExpect(jsonPath("$.items[*].issueDate").value(contains("2026-02-01", "2026-02-10")));
    }

    @Test
    void aSortCannotReachIntoTheQuery() throws Exception {
        assertRefused(mockMvc.perform(get(Api.path("/expenses")).param("sort", "building.owner.keycloakId")
                        .with(OWNER)),
                HttpStatus.BAD_REQUEST, "invalid_sort");
    }

    @Test
    void assistantsPageByTheirEmail() throws Exception {
        scenario.createBuilding(OWNER, "Alpha");
        AppUser owner = users.findByKeycloakId("owner-paging").orElseThrow();
        for (String name : new String[] {"carla", "anna", "bert"}) {
            AppUser assistant = testData.createUser("assistant-" + name, name + "@example.com", name, "Test");
            testData.assign(owner, assistant, Set.of(Permission.BUILDING_READ));
        }

        mockMvc.perform(get(Api.path("/assistants")).param("limit", "2").param("offset", "1").with(OWNER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].email").value(contains("bert@example.com", "carla@example.com")))
                .andExpect(jsonPath("$.total").value(3));
        mockMvc.perform(get(Api.path("/assistants")).param("sort", "-email").param("limit", "1").with(OWNER))
                .andExpect(jsonPath("$.items[*].email").value(contains("carla@example.com")));
    }

    @Test
    void anOffsetPastTheEndIsAnEmptyPageWithTheTotal() throws Exception {
        scenario.createBuilding(OWNER, "Alpha");

        mockMvc.perform(get(Api.path("/buildings")).param("offset", "10").with(OWNER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void aLimitOutsideOneToTwoHundredIsAValidationErrorOfTheQuery() throws Exception {
        for (String limit : new String[] {"0", "201", "abc"}) {
            assertRefused(mockMvc.perform(get(Api.path("/buildings")).param("limit", limit).with(OWNER)),
                    HttpStatus.UNPROCESSABLE_CONTENT, "validation_error")
                    .andExpect(jsonPath("$.error.fields[0].loc").value(contains("query", "limit")));
        }
        assertRefused(mockMvc.perform(get(Api.path("/buildings")).param("offset", "-1").with(OWNER)),
                HttpStatus.UNPROCESSABLE_CONTENT, "validation_error")
                .andExpect(jsonPath("$.error.fields[0].loc").value(contains("query", "offset")));
    }

    @Test
    void aSortTheListDoesNotAllowIsRefusedWithTheAllowedNames() throws Exception {
        assertRefused(mockMvc.perform(get(Api.path("/buildings")).param("sort", "owner.keycloakId").with(OWNER)),
                HttpStatus.BAD_REQUEST, "invalid_sort")
                .andExpect(jsonPath("$.error.allowed").value(contains("currency", "name")));
    }
}
