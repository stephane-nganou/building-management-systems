package com.bms.access;

import java.util.List;

import com.bms.support.AbstractIntegrationTest;
import com.bms.support.Api;
import com.bms.support.ScenarioBuilder;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static com.bms.support.Jwts.asAdmin;
import static com.bms.support.Jwts.asAssistant;
import static com.bms.support.Jwts.asUser;
import static com.bms.support.Refusals.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AssistantAccessIntegrationTest extends AbstractIntegrationTest {

    private static final RequestPostProcessor OWNER = asUser("owner-a", "owner-a@example.com");
    private static final RequestPostProcessor ASSISTANT = asAssistant("assistant-a", "assistant-a@example.com");

    @Autowired
    private ScenarioBuilder scenario;

    @Autowired
    private JdbcTemplate jdbc;

    /** The assistant must exist locally before they can be granted access. */
    private void assistantSignsInOnce() throws Exception {
        mockMvc.perform(get(Api.path("/me")).with(ASSISTANT)).andExpect(status().isOk());
    }

    private void grant(String permissions) throws Exception {
        String body = """
                {"email":"assistant-a@example.com","firstName":"Adam","lastName":"Assistant",
                 "permissions":[%s]}
                """.formatted(permissions);
        mockMvc.perform(post(Api.path("/assistants")).with(OWNER)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
    }

    @Test
    void assistantWithoutAGrantSeesNothing() throws Exception {
        scenario.createBuilding(OWNER, "Hauptstrasse 1");
        assistantSignsInOnce();

        String list = mockMvc.perform(get(Api.path("/buildings")).with(ASSISTANT))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<List<?>>read(list, "$.items")).isEmpty();
    }

    @Test
    void readGrantLetsTheAssistantReadButNotWrite() throws Exception {
        String building = scenario.createBuilding(OWNER, "Hauptstrasse 1");
        assistantSignsInOnce();
        grant("\"BUILDING_READ\"");

        mockMvc.perform(get(Api.path("/buildings/") + building).with(ASSISTANT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Hauptstrasse 1"));

        // Writing needs BUILDING_WRITE, which was not granted.
        assertRefused(mockMvc.perform(post(Api.path("/buildings/") + building + "/apartments").with(ASSISTANT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"label":"2B","rooms":2,"bedrooms":1,"bathrooms":1,"kitchens":1,"toilets":1,
                                 "baseRent":700.00,"utilitiesAdvance":100.00,"status":"VACANT"}
                                """)), HttpStatus.NOT_FOUND, "building_not_found");
    }

    @Test
    void writeGrantLetsTheAssistantCreateApartments() throws Exception {
        String building = scenario.createBuilding(OWNER, "Hauptstrasse 1");
        assistantSignsInOnce();
        grant("\"BUILDING_READ\",\"APARTMENT_READ\",\"APARTMENT_WRITE\"");

        String apartment = scenario.createApartment(ASSISTANT, building, "2B", "700.00");
        assertThat(apartment).isNotBlank();

        mockMvc.perform(get(Api.path("/apartments")).param("buildingId", building).with(ASSISTANT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    /** A building's tenants are read under TENANT_READ, not the apartments' grant (BM-60). */
    @Test
    void aBuildingsTenantsNeedTheTenantGrant() throws Exception {
        String building = scenario.createBuilding(OWNER, "Hauptstrasse 1");
        scenario.createTenant(OWNER, scenario.createApartment(OWNER, building, "2B", "700.00"), "Meier");
        assistantSignsInOnce();
        grant("\"BUILDING_READ\",\"APARTMENT_READ\"");

        assertRefused(mockMvc.perform(get(Api.path("/tenants")).param("buildingId", building).with(ASSISTANT)),
                HttpStatus.NOT_FOUND, "building_not_found");
    }

    @Test
    void theTenantGrantReadsABuildingsTenants() throws Exception {
        String building = scenario.createBuilding(OWNER, "Hauptstrasse 1");
        scenario.createTenant(OWNER, scenario.createApartment(OWNER, building, "2B", "700.00"), "Meier");
        assistantSignsInOnce();
        grant("\"BUILDING_READ\",\"TENANT_READ\"");

        mockMvc.perform(get(Api.path("/tenants")).param("buildingId", building).with(ASSISTANT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].lastName").value(org.hamcrest.Matchers.contains("Meier")));
    }

    @Test
    void revokingTheGrantRemovesAccessAgain() throws Exception {
        String building = scenario.createBuilding(OWNER, "Hauptstrasse 1");
        assistantSignsInOnce();
        grant("\"BUILDING_READ\"");

        String assistants = mockMvc.perform(get(Api.path("/assistants")).with(OWNER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andReturn().getResponse().getContentAsString();
        String assignmentId = JsonPath.read(assistants, "$.items[0].id");

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .delete(Api.path("/assistants/") + assignmentId).with(OWNER))
                .andExpect(status().isNoContent());

        assertRefused(mockMvc.perform(get(Api.path("/buildings/") + building).with(ASSISTANT)),
                HttpStatus.NOT_FOUND, "building_not_found");
    }

    @Test
    void meReportsTheDelegationsTheAssistantHolds() throws Exception {
        scenario.createBuilding(OWNER, "Hauptstrasse 1");
        assistantSignsInOnce();
        grant("\"BUILDING_READ\",\"EXPENSE_READ\"");

        mockMvc.perform(get(Api.path("/me")).with(ASSISTANT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("assistant-a@example.com"))
                .andExpect(jsonPath("$.owner").value(false))
                .andExpect(jsonPath("$.permissions.length()").value(2))
                .andExpect(jsonPath("$.assistingFor.length()").value(1))
                .andExpect(jsonPath("$.assistingFor[0].permissions.length()").value(2));
    }

    /** An owner holds every permission implicitly, which is what hides nothing from them. */
    @Test
    void meReportsAnOwnerAsHoldingEveryPermission() throws Exception {
        mockMvc.perform(get(Api.path("/me")).with(OWNER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.owner").value(true))
                .andExpect(jsonPath("$.permissions.length()").value(Permission.values().length))
                .andExpect(jsonPath("$.assistingFor.length()").value(0));
    }

    @Test
    void addingAnUnknownEmailCreatesTheAccountAndReturnsItsPasswordOnce() throws Exception {
        given(keycloak.createUser(eq("new-assistant@example.com"), eq("Nora"), eq("New"),
                anyString(), eq("assistant"), eq(true))).willReturn("kc-new-assistant");
        mockMvc.perform(get(Api.path("/me")).with(OWNER)).andExpect(status().isOk());

        String created = mockMvc.perform(post(Api.path("/assistants")).with(OWNER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"new-assistant@example.com","firstName":"Nora","lastName":"New",
                                 "permissions":["BUILDING_READ"]}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("new-assistant@example.com"))
                .andExpect(jsonPath("$.temporaryPassword").isNotEmpty())
                .andReturn().getResponse().getContentAsString();

        // Listing them again never repeats the password.
        mockMvc.perform(get(Api.path("/assistants")).with(OWNER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].temporaryPassword").doesNotExist());

        String assignmentId = JsonPath.read(created, "$.id");
        mockMvc.perform(post(Api.path("/assistants/") + assignmentId + "/password").with(OWNER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.temporaryPassword").isNotEmpty());
        // Never a temporary password in Keycloak: the obligation to replace it
        // is ours, and it is discharged on our own screen.
        verify(keycloak).resetPassword(eq("kc-new-assistant"), anyString());
    }

    @Test
    void ownerCannotAddThemselfAsAssistant() throws Exception {
        mockMvc.perform(get(Api.path("/me")).with(OWNER)).andExpect(status().isOk());

        assertRefused(mockMvc.perform(post(Api.path("/assistants")).with(OWNER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"owner-a@example.com","firstName":"Olivia","lastName":"Owner",
                                 "permissions":["BUILDING_READ"]}
                                """)), HttpStatus.UNPROCESSABLE_CONTENT, "assistant_self");
    }

    /**
     * The owner who created an assistant can be deleted. The assistant stays, for
     * anyone else they work for, with nobody left who can reset their password.
     */
    @Test
    void deletingTheCreatorKeepsTheAssistantWithoutACreator() throws Exception {
        given(keycloak.createUser(eq("kept@example.com"), eq("Kim"), eq("Kept"),
                anyString(), eq("assistant"), eq(true))).willReturn("kc-kept");
        mockMvc.perform(get(Api.path("/me")).with(OWNER)).andExpect(status().isOk());
        mockMvc.perform(post(Api.path("/assistants")).with(OWNER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"kept@example.com","firstName":"Kim","lastName":"Kept",
                                 "permissions":["BUILDING_READ"]}
                                """))
                .andExpect(status().isCreated());

        jdbc.update("delete from app_user where keycloak_id = 'owner-a'");

        assertThat(jdbc.queryForObject(
                "select created_by_owner_id is null from app_user where keycloak_id = 'kc-kept'",
                Boolean.class)).isTrue();
    }

    /** An owner is not an assistant, so linking one and resetting it cannot take it over. */
    @Test
    void ownerCannotAddAnotherOwnerAsAssistant() throws Exception {
        mockMvc.perform(get(Api.path("/me")).with(OWNER)).andExpect(status().isOk());
        mockMvc.perform(get(Api.path("/me")).with(asUser("owner-b", "owner-b@example.com")))
                .andExpect(status().isOk());

        assertRefused(mockMvc.perform(post(Api.path("/assistants")).with(OWNER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"owner-b@example.com","firstName":"Bob","lastName":"Owner",
                                 "permissions":["BUILDING_READ"]}
                                """)), HttpStatus.UNPROCESSABLE_CONTENT, "assistant_not_assistant");
    }

    /** The administrator is not an assistant either. */
    @Test
    void ownerCannotAddTheAdministratorAsAssistant() throws Exception {
        mockMvc.perform(get(Api.path("/me")).with(OWNER)).andExpect(status().isOk());
        mockMvc.perform(get(Api.path("/me")).with(asAdmin("admin-a", "admin-a@example.com")))
                .andExpect(status().isOk());

        assertRefused(mockMvc.perform(post(Api.path("/assistants")).with(OWNER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"admin-a@example.com","firstName":"Ada","lastName":"Admin",
                                 "permissions":["BUILDING_READ"]}
                                """)), HttpStatus.UNPROCESSABLE_CONTENT, "assistant_not_assistant");
    }

    /**
     * An assistant who signed in on their own, rather than being created by this
     * owner, keeps their own password; the owner cannot reset it.
     */
    @Test
    void ownerCannotResetThePasswordOfAnAssistantTheyDidNotCreate() throws Exception {
        assistantSignsInOnce();
        grant("\"BUILDING_READ\"");
        String assistants = mockMvc.perform(get(Api.path("/assistants")).with(OWNER))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String assignmentId = JsonPath.read(assistants, "$.items[0].id");

        assertRefused(mockMvc.perform(post(Api.path("/assistants/") + assignmentId + "/password").with(OWNER)),
                HttpStatus.UNPROCESSABLE_CONTENT, "assistant_not_managed");
    }
}
