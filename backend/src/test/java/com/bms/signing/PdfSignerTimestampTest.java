package com.bms.signing;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import com.bms.support.Pdfs.ValidationData;
import com.bms.support.StandInAuthority;
import org.bouncycastle.cms.SignerInformation;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import static com.bms.signing.PdfSignerTest.blankPdf;
import static com.bms.support.Pdfs.signerOf;
import static com.bms.support.Pdfs.stamps;
import static com.bms.support.Pdfs.timestampOf;
import static com.bms.support.Pdfs.validationData;
import static com.bms.support.Pdfs.verifies;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * A timestamp authority dates the signature (B-T), and the certificates and
 * OCSP answers to check it later are stored in the document (B-LT). What
 * cannot be had is left out, and the signature still verifies.
 */
class PdfSignerTimestampTest {

    private static final String ISSUER = "Building Management";
    private static final Instant SIGNED_AT = Instant.parse("2026-10-06T09:30:00Z");
    private static final String NOBODY = "http://127.0.0.1:1/";

    private static final StandInAuthority AUTHORITY = StandInAuthority.start();
    private static final SigningKey KEY = AUTHORITY.issue(ISSUER, AUTHORITY.ocspUrl());

    @AfterAll
    static void stopTheAuthority() {
        AUTHORITY.close();
    }

    @Test
    void theSignatureCarriesTheAuthoritysTokenOverItsValue() throws Exception {
        SignerInformation signer = signerOf(sign(KEY, AUTHORITY.url()));

        assertThat(stamps(timestampOf(signer).orElseThrow(), signer, AUTHORITY.certificate())).isTrue();
        assertThat(verifies(signer, KEY.certificate())).isTrue();
    }

    @Test
    void theDocumentStoresEveryCertificateAndAGoodAnswerForEachIssuedOne() throws Exception {
        ValidationData data = validationData(sign(KEY, AUTHORITY.url())).orElseThrow();

        assertThat(data.certificates())
                .containsExactlyInAnyOrder(KEY.certificate(), AUTHORITY.root(), AUTHORITY.certificate());
        assertAnsweredFor(data, KEY.certificate(), AUTHORITY.certificate());
    }

    /** pyHanko refuses a file whose update writes an object twice; the catalog once was. */
    @Test
    void theValidationDataUpdateWritesEachObjectOnce() throws Exception {
        String text = new String(sign(KEY, AUTHORITY.url()), StandardCharsets.ISO_8859_1);
        String lastUpdate = text.substring(text.lastIndexOf("%%EOF", text.length() - 7));

        List<String> objects = Pattern.compile("(?m)^(\\d+) 0 obj$").matcher(lastUpdate).results()
                .map(match -> match.group(1)).toList();

        assertThat(objects).isNotEmpty().doesNotHaveDuplicates();
    }

    /**
     * DigiCert sends its root cross-signed by an older one it leaves out. The
     * chain ends there, and the copy is not stored: pyHanko found it by key
     * before the self-signed root and refused the root's OCSP answers.
     */
    @Test
    void aRootCrossSignedByOneLeftOutEndsTheChainAndIsNotStored() throws Exception {
        X509Certificate crossSignedRoot = AUTHORITY.crossSignedRoot();
        SigningKey crossSigned = new SigningKey(KEY.privateKey(), List.of(KEY.certificate(), crossSignedRoot));

        ValidationData data = validationData(sign(crossSigned, AUTHORITY.url())).orElseThrow();

        assertAnsweredFor(data, KEY.certificate(), AUTHORITY.certificate());
        assertThat(data.certificates()).doesNotContain(crossSignedRoot);
    }

    @Test
    void aSignerWithoutItsIssuerLeavesTheDocumentWithoutValidationData() throws Exception {
        SigningKey alone = new SigningKey(KEY.privateKey(), List.of(KEY.certificate()));

        assertThat(validationData(sign(alone, NOBODY))).isEmpty();
    }

    @Test
    void anUnreachableAuthorityLeavesTheSignatureWithoutATimestamp() throws Exception {
        SignerInformation signer = signerOf(sign(KEY, NOBODY));

        assertThat(timestampOf(signer)).isEmpty();
        assertThat(verifies(signer, KEY.certificate())).isTrue();
    }

    @Test
    void anUnreachableResponderLeavesTheDocumentWithoutValidationData() throws Exception {
        SigningKey unanswered = AUTHORITY.issue(ISSUER, NOBODY + "ocsp");
        byte[] pdf = sign(unanswered, AUTHORITY.url());

        assertThat(validationData(pdf)).isEmpty();
        assertThat(timestampOf(signerOf(pdf))).isPresent();
        assertThat(verifies(signerOf(pdf), unanswered.certificate())).isTrue();
    }

    @Test
    void withoutAnAuthorityTheSignatureIsBaselineB() throws Exception {
        byte[] pdf = new PdfSigner(KEY, Optional.empty()).sign(blankPdf(), ISSUER, SIGNED_AT);

        assertThat(timestampOf(signerOf(pdf))).isEmpty();
        assertThat(validationData(pdf)).isEmpty();
    }

    private static byte[] sign(SigningKey key, String tsaUrl) throws Exception {
        PdfSigner signer = new PdfSigner(key, Optional.of(new TimestampAuthority(URI.create(tsaUrl))));
        return signer.sign(blankPdf(), ISSUER, SIGNED_AT);
    }

    private static void assertAnsweredFor(ValidationData data, X509Certificate... certificates) throws Exception {
        assertThat(data.goodSerials()).containsExactlyInAnyOrderElementsOf(
                Arrays.stream(certificates).map(X509Certificate::getSerialNumber).toList());
    }
}
