package com.bms.admin;

import java.time.LocalDate;
import java.util.Set;

import com.bms.access.Permission;
import com.bms.support.AbstractIntegrationTest;
import com.bms.support.Api;
import com.bms.support.ScenarioBuilder;
import com.bms.user.AppUser;
import com.bms.user.AppUserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static com.bms.support.Jwts.asAdmin;
import static com.bms.support.Jwts.asAssistant;
import static com.bms.support.Jwts.asUser;
import static com.bms.support.Refusals.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminAccountIntegrationTest extends AbstractIntegrationTest {

    private static final RequestPostProcessor ADMIN = asAdmin("admin-a", "admin@example.com");
    private static final RequestPostProcessor OWNER = asUser("owner-a", "owner-a@example.com");
    private static final RequestPostProcessor ASSISTANT = asAssistant("assistant-a", "assistant-a@example.com");

    private static final LocalDate TODAY = LocalDate.now();

    @Autowired
    private ScenarioBuilder scenario;

    @Autowired
    private AppUserRepository users;

    private AppUser owner;

    @BeforeEach
    void anOwnerWithABuildingAndAnAssistant() throws Exception {
        scenario.createBuilding(OWNER, "Hauptstrasse 1");
        mockMvc.perform(get(Api.path("/me")).with(ASSISTANT)).andExpect(status().isOk());
        mockMvc.perform(get(Api.path("/me")).with(ADMIN)).andExpect(status().isOk());
        owner = users.findByKeycloakId("owner-a").orElseThrow();
        testData.assign(owner, users.findByKeycloakId("assistant-a").orElseThrow(), Set.of(Permission.BUILDING_READ));
    }

    @Test
    void onlyAnAdministratorReachesTheAdminApi() throws Exception {
        assertRefused(mockMvc.perform(get(Api.path("/admin/accounts")).with(OWNER)), HttpStatus.FORBIDDEN, "forbidden");
        assertRefused(mockMvc.perform(get(Api.path("/admin/accounts")).with(ASSISTANT)),
                HttpStatus.FORBIDDEN, "forbidden");
        mockMvc.perform(get(Api.path("/admin/accounts")).with(ADMIN)).andExpect(status().isOk());
    }

    /** Sorted and cut in memory, since the standing is worked out per owner. */
    @Test
    void accountsAndPeriodsPageInTheOrderAsked() throws Exception {
        scenario.createBuilding(asUser("owner-b", "owner-b@example.com"), "Elsewhere");
        testData.expire("owner-b");

        mockMvc.perform(get(Api.path("/admin/accounts")).param("limit", "1").param("offset", "1").with(ADMIN))
                .andExpect(jsonPath("$.items[*].email").value(contains("owner-b@example.com")))
                .andExpect(jsonPath("$.total").value(2));
        mockMvc.perform(get(Api.path("/admin/accounts")).param("sort", "-status").with(ADMIN))
                .andExpect(jsonPath("$.items[*].status").value(contains("EXPIRED", "ACTIVE")));
        mockMvc.perform(get(Api.path("/admin/accounts")).param("status", "ACTIVE").param("offset", "1").with(ADMIN))
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.total").value(1));
        assertRefused(mockMvc.perform(get(Api.path("/admin/accounts")).param("sort", "keycloakId").with(ADMIN)),
                HttpStatus.BAD_REQUEST, "invalid_sort")
                .andExpect(jsonPath("$.error.allowed").value(contains(
                        "assistants", "buildings", "createdAt", "email", "endsOn", "name", "status")));

        testData.setPeriod("owner-a", TODAY.minusYears(1), TODAY.minusMonths(6));
        mockMvc.perform(post(Api.path("/admin/accounts/") + owner.getId() + "/periods").with(ADMIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"startsOn\":\"%s\",\"endsOn\":\"%s\"}".formatted(TODAY, TODAY.plusYears(1))))
                .andExpect(status().isCreated());
        mockMvc.perform(get(Api.path("/admin/accounts/") + owner.getId() + "/periods").param("limit", "1").with(ADMIN))
                .andExpect(jsonPath("$.items[*].startsOn").value(contains(TODAY.toString())))
                .andExpect(jsonPath("$.total").value(2));
        mockMvc.perform(get(Api.path("/admin/accounts/") + owner.getId() + "/periods").param("sort", "startsOn")
                        .with(ADMIN))
                .andExpect(jsonPath("$.items[*].startsOn").value(contains(
                        TODAY.minusYears(1).toString(), TODAY.toString())));
    }

    /** Assistants and administrators are not customers; they never had a subscription. */
    @Test
    void theListHoldsOwnersOnlyWithWhatTheyHaveAndWhereTheyStand() throws Exception {
        mockMvc.perform(get(Api.path("/admin/accounts")).with(ADMIN))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].email").value("owner-a@example.com"))
                .andExpect(jsonPath("$.items[0].buildings").value(1))
                .andExpect(jsonPath("$.items[0].assistants").value(1))
                .andExpect(jsonPath("$.items[0].status").value("ACTIVE"))
                .andExpect(jsonPath("$.items[0].endsOn").value(TODAY.plusDays(29).toString()))
                .andExpect(jsonPath("$.items[0].temporaryPassword").doesNotExist());
    }

    @Test
    void theListFiltersByStanding() throws Exception {
        testData.expire("owner-a");

        mockMvc.perform(get(Api.path("/admin/accounts")).param("status", "ACTIVE").with(ADMIN))
                .andExpect(jsonPath("$.items.length()").value(0));
        mockMvc.perform(get(Api.path("/admin/accounts")).param("status", "EXPIRED").with(ADMIN))
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void anAdministratorSignsAnOwnerUpWithAPasswordToHandOver() throws Exception {
        given(keycloak.createUser(eq("new@example.com"), eq("Nina"), eq("Neu"), anyString(), eq("owner"), eq(true)))
                .willReturn("kc-nina");

        mockMvc.perform(post(Api.path("/admin/accounts")).with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"new@example.com","firstName":"Nina","lastName":"Neu"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.temporaryPassword").isNotEmpty());

        assertThat(users.findByKeycloakId("kc-nina").orElseThrow().isMustChangePassword()).isTrue();
    }

    @Test
    void addingAPeriodThatCoversTodayRenewsAnExpiredOwner() throws Exception {
        testData.expire("owner-a");

        mockMvc.perform(post(Api.path("/admin/accounts/") + owner.getId() + "/periods").with(ADMIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"startsOn":"%s","endsOn":"%s","note":"Paid for a year"}
                                """.formatted(TODAY, TODAY.plusYears(1))))
                .andExpect(status().isCreated());

        mockMvc.perform(get(Api.path("/admin/accounts/") + owner.getId() + "/periods").with(ADMIN))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].note").value("Paid for a year"));
        mockMvc.perform(post(Api.path("/buildings")).with(OWNER).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Nebenstrasse 2\",\"currency\":\"EUR\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void aPeriodCannotEndBeforeItStarts() throws Exception {
        assertRefused(mockMvc.perform(post(Api.path("/admin/accounts/") + owner.getId() + "/periods").with(ADMIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"startsOn":"2026-05-01","endsOn":"2026-04-30"}
                                """)), HttpStatus.UNPROCESSABLE_CONTENT, "subscription_range");
    }

    @Test
    void endingTheSubscriptionMakesYesterdayItsLastDay() throws Exception {
        testData.setPeriod("owner-a", TODAY.minusDays(10), TODAY.plusDays(10));

        mockMvc.perform(post(Api.path("/admin/accounts/") + owner.getId() + "/periods/end").with(ADMIN))
                .andExpect(status().isNoContent());

        mockMvc.perform(get(Api.path("/admin/accounts")).with(ADMIN))
                .andExpect(jsonPath("$.items[0].status").value("EXPIRED"))
                .andExpect(jsonPath("$.items[0].endsOn").value(TODAY.minusDays(1).toString()));
    }

    /** A trial that began today is cut short, not deleted: the owner stays a customer who can be renewed. */
    @Test
    void endingASubscriptionThatBeganTodayKeepsTheOwnerOnTheList() throws Exception {
        testData.setPeriod("owner-a", TODAY, TODAY.plusDays(29));

        mockMvc.perform(post(Api.path("/admin/accounts/") + owner.getId() + "/periods/end").with(ADMIN))
                .andExpect(status().isNoContent());

        mockMvc.perform(get(Api.path("/admin/accounts")).with(ADMIN))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].status").value("EXPIRED"));
        mockMvc.perform(get(Api.path("/admin/accounts/") + owner.getId() + "/periods").with(ADMIN))
                .andExpect(jsonPath("$.items[0].startsOn").value(TODAY.toString()))
                .andExpect(jsonPath("$.items[0].endsOn").value(TODAY.minusDays(1).toString()));
    }

    @Test
    void suspendingDisablesTheAccountInKeycloakAndReactivatingEnablesIt() throws Exception {
        mockMvc.perform(post(Api.path("/admin/accounts/") + owner.getId() + "/suspension").with(ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));
        verify(keycloak).setEnabled("owner-a", false);
        assertRefused(mockMvc.perform(get(Api.path("/buildings")).with(OWNER)),
                HttpStatus.FORBIDDEN, "account_suspended");

        mockMvc.perform(delete(Api.path("/admin/accounts/") + owner.getId() + "/suspension").with(ADMIN))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        verify(keycloak).setEnabled("owner-a", true);
        mockMvc.perform(get(Api.path("/buildings")).with(OWNER)).andExpect(status().isOk());
    }

    @Test
    void anAssistantIsNotAnAccountTheAdministratorManages() throws Exception {
        AppUser assistant = users.findByKeycloakId("assistant-a").orElseThrow();

        assertRefused(mockMvc.perform(post(Api.path("/admin/accounts/") + assistant.getId() + "/suspension").with(ADMIN)),
                HttpStatus.NOT_FOUND, "account_not_found");
    }
}
