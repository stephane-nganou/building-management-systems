package com.bms.access;

import com.bms.support.AbstractIntegrationTest;
import com.bms.support.Api;
import com.bms.support.ScenarioBuilder;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static com.bms.support.Jwts.asAdmin;
import static com.bms.support.Jwts.asAssistant;
import static com.bms.support.Jwts.asUser;
import static com.bms.support.Jwts.withoutRole;
import static com.bms.support.Refusals.assertRefused;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * What happens to an owner's assistants when the owner is suspended or lets
 * their subscription lapse, and what an account with no role may do.
 */
class AssistantLifecycleIntegrationTest extends AbstractIntegrationTest {

    private static final RequestPostProcessor OWNER = asUser("owner-a", "owner-a@example.com");
    private static final RequestPostProcessor ASSISTANT = asAssistant("assistant-a", "assistant-a@example.com");

    @Autowired
    private ScenarioBuilder scenario;

    private String building;
    private String assignment;

    @BeforeEach
    void anAssistantWhoMayReadBuildings() throws Exception {
        building = scenario.createBuilding(OWNER, "Hauptstrasse 1");
        mockMvc.perform(get(Api.path("/me")).with(ASSISTANT)).andExpect(status().isOk());
        String granted = mockMvc.perform(post(Api.path("/assistants")).with(OWNER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"assistant-a@example.com","firstName":"Adam","lastName":"Assistant",
                                 "permissions":["BUILDING_READ"]}
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        assignment = JsonPath.read(granted, "$.id");
    }

    private void permissions(String list, int expectedStatus) throws Exception {
        mockMvc.perform(put(Api.path("/assistants/") + assignment).with(OWNER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"permissions\":[%s]}".formatted(list)))
                .andExpect(status().is(expectedStatus));
    }

    @Test
    void aSuspendedOwnersAssistantLosesAccessToo() throws Exception {
        mockMvc.perform(get(Api.path("/buildings/") + building).with(ASSISTANT)).andExpect(status().isOk());

        testData.suspend("owner-a");

        assertRefused(mockMvc.perform(get(Api.path("/buildings/") + building).with(ASSISTANT)),
                HttpStatus.NOT_FOUND, "building_not_found");
        mockMvc.perform(get(Api.path("/buildings")).with(ASSISTANT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
        // Still listed, so the assistant sees why, but granting nothing.
        mockMvc.perform(get(Api.path("/me")).with(ASSISTANT))
                .andExpect(jsonPath("$.assistingFor[0].ownerStatus").value("SUSPENDED"))
                .andExpect(jsonPath("$.permissions.length()").value(0));
    }

    @Test
    void anOwnerWhoseSubscriptionLapsedCanStillRevokeAnAssistant() throws Exception {
        testData.expire("owner-a");

        mockMvc.perform(delete(Api.path("/assistants/") + assignment).with(OWNER)).andExpect(status().isNoContent());
        assertRefused(mockMvc.perform(get(Api.path("/buildings/") + building).with(ASSISTANT)),
                HttpStatus.NOT_FOUND, "building_not_found");
    }

    @Test
    void anOwnerWhoseSubscriptionLapsedCanNarrowButNotWidenPermissions() throws Exception {
        testData.expire("owner-a");

        permissions("\"BUILDING_READ\",\"BUILDING_WRITE\"", 403);
        permissions("", 200);
    }

    @Test
    void anAccountWithNoRoleOwnsNothing() throws Exception {
        RequestPostProcessor nobody = withoutRole("kc-nobody", "nobody@example.com");

        mockMvc.perform(get(Api.path("/me")).with(nobody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.owner").value(false))
                .andExpect(jsonPath("$.subscription").doesNotExist())
                .andExpect(jsonPath("$.permissions.length()").value(0));
        assertRefused(mockMvc.perform(post(Api.path("/buildings")).with(nobody)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Mine\",\"currency\":\"EUR\"}")), HttpStatus.FORBIDDEN, "forbidden");
        assertRefused(mockMvc.perform(get(Api.path("/assistants")).with(nobody)), HttpStatus.FORBIDDEN, "forbidden");
    }

    /** It is not an assistant either, so no owner can link it and manage it. */
    @Test
    void anAccountWithNoRoleCannotBeAddedAsAnAssistant() throws Exception {
        mockMvc.perform(get(Api.path("/me")).with(withoutRole("kc-nobody", "nobody@example.com")))
                .andExpect(status().isOk());

        assertRefused(mockMvc.perform(post(Api.path("/assistants")).with(OWNER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"nobody@example.com","firstName":"No","lastName":"Body",
                                 "permissions":["BUILDING_READ"]}
                                """)), HttpStatus.UNPROCESSABLE_CONTENT, "assistant_not_assistant");
    }

    @Test
    void neitherAnAssistantNorTheAdministratorStartsABuilding() throws Exception {
        for (RequestPostProcessor caller : new RequestPostProcessor[] {
                ASSISTANT, asAdmin("admin-a", "admin-a@example.com")}) {
            assertRefused(mockMvc.perform(post(Api.path("/buildings")).with(caller)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"Mine\",\"currency\":\"EUR\"}")), HttpStatus.FORBIDDEN, "forbidden");
        }
        assertRefused(mockMvc.perform(get(Api.path("/assistants")).with(ASSISTANT)), HttpStatus.FORBIDDEN, "forbidden");
    }
}
