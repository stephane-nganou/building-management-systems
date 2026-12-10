package com.bms.i18n;

import java.util.List;
import java.util.UUID;

import com.bms.support.AbstractIntegrationTest;
import com.bms.support.Api;
import com.bms.support.ScenarioBuilder;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static com.bms.support.Jwts.asUser;
import static com.bms.support.Pdfs.text;
import static com.bms.support.Refusals.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * What the server writes itself (generated lines, the PDF) follows
 * `Accept-Language`. A refusal does not: it is a code, which the client
 * translates.
 */
class LanguageIntegrationTest extends AbstractIntegrationTest {

    private static final RequestPostProcessor OWNER = asUser("owner-lang", "owner-lang@example.com");

    @Autowired
    private ScenarioBuilder scenario;

    @Test
    void aRefusalIsTheSameCodeAndEnglishMessageInEveryLanguage() throws Exception {
        UUID missing = UUID.randomUUID();

        for (String language : List.of("en", "fr", "de-DE", "es-ES", "it")) {
            assertRefused(mockMvc.perform(get(Api.path("/buildings/") + missing).with(OWNER)
                            .header(HttpHeaders.ACCEPT_LANGUAGE, language)), HttpStatus.NOT_FOUND, "building_not_found")
                    .andExpect(jsonPath("$.error.message").value("Building not found"))
                    .andExpect(jsonPath("$.error.id").value(missing.toString()));
        }
    }

    /**
     * German writes its dates with dots, English and French with slashes. The
     * umlauts have to read back out of the PDF as the letters they are.
     */
    @Test
    void anInvoiceCreatedInGermanReadsInGermanWithGermanDates() throws Exception {
        String building = scenario.createBuilding(OWNER, "Lindenweg 3");
        String apartment = scenario.createApartment(OWNER, building, "3C", "900.00");
        String tenant = scenario.createTenant(OWNER, apartment, "Schulz");

        String body = """
                {"tenantId":"%s","type":"RENT","periodStart":"2026-03-01","periodEnd":"2026-03-31",
                 "issueDate":"2026-03-01","dueDate":"2026-03-15"}
                """.formatted(tenant);
        String created = mockMvc.perform(post(Api.path("/invoices")).with(OWNER)
                        .header(HttpHeaders.ACCEPT_LANGUAGE, "de")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines[0].description").value("Miete 3C"))
                .andExpect(jsonPath("$.lines[0].unit").value("Monat"))
                .andExpect(jsonPath("$.lines[1].description").value("Nebenkostenvorauszahlung"))
                .andReturn().getResponse().getContentAsString();

        String invoiceId = com.jayway.jsonpath.JsonPath.read(created, "$.id");

        assertThat(pdfText(invoiceId, "de"))
                .contains("Mietrechnung", "Rechnung an", "Abrechnungszeitraum", "Zu zahlender Betrag")
                .contains("Fällig am", "Bitte überweisen Sie den Gesamtbetrag bis zum 15.03.2026")
                .contains("Miete 3C", "Nebenkostenvorauszahlung")
                .doesNotContain("15/03/2026", "Total due");

        assertThat(pdfText(invoiceId, "en"))
                .contains("15/03/2026")
                .doesNotContain("15.03.2026");
    }

    /** Spanish, from a regional header: its accents read back out of the PDF as the letters they are. */
    @Test
    void anInvoiceCreatedInSpanishReadsInSpanish() throws Exception {
        String building = scenario.createBuilding(OWNER, "Calle Mayor 5");
        String apartment = scenario.createApartment(OWNER, building, "4A", "800.00");
        String tenant = scenario.createTenant(OWNER, apartment, "García");

        String body = """
                {"tenantId":"%s","type":"RENT","periodStart":"2026-03-01","periodEnd":"2026-03-31",
                 "issueDate":"2026-03-01","dueDate":"2026-03-15"}
                """.formatted(tenant);
        String created = mockMvc.perform(post(Api.path("/invoices")).with(OWNER)
                        .header(HttpHeaders.ACCEPT_LANGUAGE, "es-ES,es;q=0.9")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines[0].description").value("Alquiler 4A"))
                .andExpect(jsonPath("$.lines[0].unit").value("mes"))
                .andExpect(jsonPath("$.lines[1].description").value("Anticipo de gastos comunes"))
                .andReturn().getResponse().getContentAsString();

        String invoiceId = com.jayway.jsonpath.JsonPath.read(created, "$.id");

        assertThat(pdfText(invoiceId, "es-ES"))
                .contains("Factura de alquiler", "Facturado a", "Período de facturación", "Total a pagar")
                .contains("Fecha de emisión", "Le rogamos que transfiera el total adeudado antes del 15/03/2026")
                .contains("Alquiler 4A", "Anticipo de gastos comunes")
                .doesNotContain("Total due");
    }

    /**
     * Rent lines are generated once, when the invoice is created, and stored.
     * They stay in the language they were written in, exactly like a line the
     * user typed; only the wording around them follows the download request.
     */
    @Test
    void generatedRentLinesAreWrittenInTheLanguageTheInvoiceWasCreatedIn() throws Exception {
        String building = scenario.createBuilding(OWNER, "Rue Principale");
        String apartment = scenario.createApartment(OWNER, building, "2B", "700.00");
        String tenant = scenario.createTenant(OWNER, apartment, "Dupont");

        String body = """
                {"tenantId":"%s","type":"RENT","periodStart":"2026-03-01","periodEnd":"2026-03-31",
                 "issueDate":"2026-03-01","dueDate":"2026-03-15"}
                """.formatted(tenant);
        String created = mockMvc.perform(post(Api.path("/invoices")).with(OWNER)
                        .header(HttpHeaders.ACCEPT_LANGUAGE, "fr")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines[0].description").value("Loyer 2B"))
                .andExpect(jsonPath("$.lines[0].unit").value("mois"))
                .andExpect(jsonPath("$.lines[1].description").value("Provision pour charges"))
                .andReturn().getResponse().getContentAsString();

        String invoiceId = com.jayway.jsonpath.JsonPath.read(created, "$.id");

        // Désignation and Quantité hold the "ti" Mona Sans would draw as one
        // ligature glyph, which reads back out of a PDF as nothing at all.
        assertThat(pdfText(invoiceId, "fr"))
                .contains("Facturé à", "Période facturée", "Total à payer", "Loyer 2B")
                .contains("Désignation", "Quantité")
                .contains("Merci de virer le total dû")
                .doesNotContain("Total due");

        // The same invoice downloaded in English: the wording around the lines
        // follows the request, the stored lines do not.
        assertThat(pdfText(invoiceId, "en"))
                .contains("Billed to", "Billing period", "Total due", "Loyer 2B")
                .contains("Description", "Quantity")
                .contains("Please transfer the total due")
                .doesNotContain("Total à payer");
    }

    private String pdfText(String invoiceId, String language) throws Exception {
        byte[] pdf = mockMvc.perform(get(Api.path("/invoices/") + invoiceId + "/pdf").with(OWNER)
                        .header(HttpHeaders.ACCEPT_LANGUAGE, language))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();

        assertThat(new String(pdf, 0, 5)).isEqualTo("%PDF-");
        return text(pdf);
    }
}
