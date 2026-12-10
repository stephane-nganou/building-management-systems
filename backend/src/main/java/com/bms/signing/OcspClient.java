package com.bms.signing;

import java.io.IOException;
import java.net.URI;
import java.security.cert.X509Certificate;

import org.bouncycastle.asn1.ASN1IA5String;
import org.bouncycastle.asn1.x509.AccessDescription;
import org.bouncycastle.asn1.x509.AuthorityInformationAccess;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateHolder;
import org.bouncycastle.cert.ocsp.BasicOCSPResp;
import org.bouncycastle.cert.ocsp.CertificateID;
import org.bouncycastle.cert.ocsp.CertificateStatus;
import org.bouncycastle.cert.ocsp.OCSPReq;
import org.bouncycastle.cert.ocsp.OCSPReqBuilder;
import org.bouncycastle.cert.ocsp.OCSPResp;
import org.bouncycastle.cert.ocsp.SingleResp;
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder;

/**
 * Asks a certificate's OCSP responder, named in the certificate itself, whether
 * it is still good: the revocation information a validator needs once the
 * responder is long gone.
 */
class OcspClient {

    /** The responder's answer that {@code certificate} is good, as it is embedded in the PDF. */
    OCSPResp status(X509Certificate certificate, X509Certificate issuer) throws Exception {
        CertificateID id = new CertificateID(
                new JcaDigestCalculatorProviderBuilder().build().get(CertificateID.HASH_SHA1),
                new JcaX509CertificateHolder(issuer), certificate.getSerialNumber());
        OCSPReq request = new OCSPReqBuilder().addRequest(id).build();

        OCSPResp response = new OCSPResp(Http.post(responder(certificate), "application/ocsp-request",
                request.getEncoded(), "OCSP responder"));
        if (response.getStatus() != OCSPResp.SUCCESSFUL) {
            throw new IOException("The OCSP responder refused with status " + response.getStatus());
        }
        requireGood((BasicOCSPResp) response.getResponseObject(), id);
        return response;
    }

    private static void requireGood(BasicOCSPResp basic, CertificateID id) throws IOException {
        for (SingleResp single : basic.getResponses()) {
            if (single.getCertID().equals(id)) {
                if (single.getCertStatus() != CertificateStatus.GOOD) {
                    throw new IOException("Certificate " + id.getSerialNumber() + " is not good");
                }
                return;
            }
        }
        throw new IOException("The OCSP responder did not answer for certificate " + id.getSerialNumber());
    }

    /** The OCSP address in the certificate's authority information access. */
    private static URI responder(X509Certificate certificate) throws Exception {
        AuthorityInformationAccess access = AuthorityInformationAccess.fromExtensions(
                new X509CertificateHolder(certificate.getEncoded()).getExtensions());
        if (access != null) {
            for (AccessDescription description : access.getAccessDescriptions()) {
                GeneralName location = description.getAccessLocation();
                if (description.getAccessMethod().equals(AccessDescription.id_ad_ocsp)
                        && location.getTagNo() == GeneralName.uniformResourceIdentifier) {
                    return URI.create(ASN1IA5String.getInstance(location.getName()).getString());
                }
            }
        }
        throw new IOException("No OCSP responder named in " + certificate.getSubjectX500Principal());
    }
}
