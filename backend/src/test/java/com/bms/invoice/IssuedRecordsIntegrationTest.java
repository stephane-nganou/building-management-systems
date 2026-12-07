package com.bms.invoice;

import java.util.UUID;

import com.bms.support.AbstractIntegrationTest;
import com.bms.support.Api;
import com.bms.support.ScenarioBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static com.bms.support.Jwts.asUser;
import static com.bms.support.Refusals.assertRefused;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Issued invoices and recorded expenses feed the profit and loss statement used
 * for tax, so deleting what they belong to must never take them along.
 */
class IssuedRecordsIntegrationTest extends AbstractIntegrationTest {

    private static final RequestPostProcessor OWNER = asUser("owner-a", "owner-a@example.com");

    @Autowired
    private ScenarioBuilder scenario;

    @Autowired
    private JdbcTemplate jdbc;

    private String building;
    private String apartment;
    private String tenant;
    private String invoice;

    @BeforeEach
    void aTenantWithADraftInvoice() throws Exception {
        building = scenario.createBuilding(OWNER, "Hauptstrasse 1");
        apartment = scenario.createApartment(OWNER, building, "2B", "700.00");
        tenant = scenario.createTenant(OWNER, apartment, "Muster");
        invoice = scenario.createRentInvoice(OWNER, tenant, "2026-01-05");
    }

    private void issue() throws Exception {
        mockMvc.perform(post(Api.path("/invoices/") + invoice + "/status").param("status", "SENT").with(OWNER))
                .andExpect(status().isOk());
    }

    @Test
    void aTenantWithAnIssuedInvoiceCannotBeDeleted() throws Exception {
        issue();

        assertRefused(mockMvc.perform(delete(Api.path("/tenants/") + tenant).with(OWNER)),
                HttpStatus.UNPROCESSABLE_CONTENT, "tenant_has_issued_invoices");
        mockMvc.perform(get(Api.path("/invoices/") + invoice).with(OWNER)).andExpect(status().isOk());
    }

    @Test
    void anApartmentWithAnIssuedInvoiceCannotBeDeleted() throws Exception {
        issue();

        assertRefused(mockMvc.perform(delete(Api.path("/apartments/") + apartment).with(OWNER)),
                HttpStatus.UNPROCESSABLE_CONTENT, "apartment_has_issued_invoices");
        mockMvc.perform(get(Api.path("/invoices/") + invoice).with(OWNER)).andExpect(status().isOk());
    }

    @Test
    void aBuildingWithAnIssuedInvoiceCannotBeDeleted() throws Exception {
        issue();

        assertRefused(mockMvc.perform(delete(Api.path("/buildings/") + building).with(OWNER)),
                HttpStatus.UNPROCESSABLE_CONTENT, "building_has_issued_invoices");
        mockMvc.perform(get(Api.path("/invoices/") + invoice).with(OWNER)).andExpect(status().isOk());
    }

    /** A paid invoice, and a cancelled one, were issued too. */
    @Test
    void aCancelledInvoiceStillCountsAsIssued() throws Exception {
        issue();
        mockMvc.perform(post(Api.path("/invoices/") + invoice + "/status").param("status", "CANCELLED").with(OWNER))
                .andExpect(status().isOk());

        assertRefused(mockMvc.perform(delete(Api.path("/tenants/") + tenant).with(OWNER)),
                HttpStatus.UNPROCESSABLE_CONTENT, "tenant_has_issued_invoices");
    }

    /** The chain the adversary review used: sent, back to draft, then deleted. */
    @Test
    void aSentInvoiceCannotBeWalkedBackToADraftAndDeleted() throws Exception {
        issue();

        assertRefused(mockMvc.perform(post(Api.path("/invoices/") + invoice + "/status").param("status", "DRAFT").with(OWNER)),
                HttpStatus.UNPROCESSABLE_CONTENT, "invoice_transition");
        assertRefused(mockMvc.perform(delete(Api.path("/invoices/") + invoice).with(OWNER)),
                HttpStatus.UNPROCESSABLE_CONTENT, "invoice_delete_draft_only");
        mockMvc.perform(get(Api.path("/invoices/") + invoice).with(OWNER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SENT"));
    }

    @Test
    void aBuildingWithAnExpenseCannotBeDeleted() throws Exception {
        String other = scenario.createBuilding(OWNER, "Nebenstrasse 2");
        String expense = scenario.createExpense(OWNER, other, "120.00", "2026-01-10");

        assertRefused(mockMvc.perform(delete(Api.path("/buildings/") + other).with(OWNER)),
                HttpStatus.UNPROCESSABLE_CONTENT, "building_has_expenses");
        mockMvc.perform(get(Api.path("/expenses/") + expense).with(OWNER)).andExpect(status().isOk());
    }

    @Test
    void draftsGoWithTheTenant() throws Exception {
        mockMvc.perform(delete(Api.path("/tenants/") + tenant).with(OWNER)).andExpect(status().isNoContent());

        assertRefused(mockMvc.perform(get(Api.path("/invoices/") + invoice).with(OWNER)),
                HttpStatus.NOT_FOUND, "invoice_not_found");
    }

    @Test
    void draftsGoWithTheApartment() throws Exception {
        mockMvc.perform(delete(Api.path("/apartments/") + apartment).with(OWNER)).andExpect(status().isNoContent());

        assertRefused(mockMvc.perform(get(Api.path("/invoices/") + invoice).with(OWNER)),
                HttpStatus.NOT_FOUND, "invoice_not_found");
    }

    @Test
    void draftsGoWithTheBuilding() throws Exception {
        mockMvc.perform(delete(Api.path("/buildings/") + building).with(OWNER)).andExpect(status().isNoContent());

        assertRefused(mockMvc.perform(get(Api.path("/invoices/") + invoice).with(OWNER)),
                HttpStatus.NOT_FOUND, "invoice_not_found");
    }

    /** Whatever the code path, the database itself keeps an issued invoice. */
    @Test
    void theDatabaseRefusesToDropAnInvoiceWithItsTenant() throws Exception {
        issue();

        assertThatThrownBy(() -> jdbc.update("delete from tenant where id = ?", UUID.fromString(tenant)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
