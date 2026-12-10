package com.bms.invoice;

import com.bms.signing.SigningKey;
import com.bms.support.AbstractIntegrationTest;
import com.bms.support.Api;
import com.bms.support.Pdfs.ValidationData;
import com.bms.support.ScenarioBuilder;
import com.bms.support.StandInAuthority;
import org.bouncycastle.cms.SignerInformation;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static com.bms.support.Jwts.asUser;
import static com.bms.support.Pdfs.signerOf;
import static com.bms.support.Pdfs.stamps;
import static com.bms.support.Pdfs.timestampOf;
import static com.bms.support.Pdfs.validationData;
import static com.bms.support.Pdfs.verifies;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * With a timestamp authority set, a downloaded invoice's signature is dated by
 * it (B-T) and carries what a validator needs later (B-LT). The authority is a
 * stand-in on a local port.
 */
class InvoiceTimestampIntegrationTest extends AbstractIntegrationTest {

    private static final RequestPostProcessor OWNER = asUser("owner-tsa", "owner-tsa@example.com");
    private static final StandInAuthority AUTHORITY = StandInAuthority.start();

    @DynamicPropertySource
    static void timestampAuthority(DynamicPropertyRegistry registry) {
        registry.add("bms.signing.tsa-url", AUTHORITY::url);
    }

    @AfterAll
    static void stopTheAuthority() {
        AUTHORITY.close();
    }

    @Autowired
    private ScenarioBuilder scenario;

    @Autowired
    private SigningKey signingKey;

    @Test
    void aSentInvoiceIsTimestampedAndCarriesItsValidationData() throws Exception {
        String building = scenario.createBuilding(OWNER, "Hauptstrasse 1");
        String apartment = scenario.createApartment(OWNER, building, "1A", "850.00");
        String tenant = scenario.createTenant(OWNER, apartment, "Meier");
        String invoice = scenario.createRentInvoice(OWNER, tenant, "2026-02-01");
        mockMvc.perform(post(Api.path("/invoices/") + invoice + "/status").param("status", "SENT").with(OWNER))
                .andExpect(status().isOk());

        byte[] pdf = mockMvc.perform(get(Api.path("/invoices/") + invoice + "/pdf").with(OWNER))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();

        SignerInformation signer = signerOf(pdf);
        assertThat(verifies(signer, signingKey.certificate())).isTrue();
        assertThat(stamps(timestampOf(signer).orElseThrow(), signer, AUTHORITY.certificate())).isTrue();

        ValidationData data = validationData(pdf).orElseThrow();
        assertThat(data.certificates())
                .containsExactlyInAnyOrder(signingKey.certificate(), AUTHORITY.certificate(), AUTHORITY.root());
        assertThat(data.goodSerials()).containsExactly(AUTHORITY.certificate().getSerialNumber());
    }
}
