package com.bms.signing;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentCatalog;
import org.bouncycastle.asn1.ASN1InputStream;
import org.bouncycastle.asn1.cms.Attribute;
import org.bouncycastle.asn1.cms.ContentInfo;
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.SignerInformation;
import org.bouncycastle.tsp.TimeStampToken;

/**
 * Long term validation data (PAdES B-LT): a document security store, appended
 * as an incremental update, holding the certificates of the signature and its
 * timestamp and an OCSP answer for each one whose issuer is among them. A
 * validator then needs no responder that may be gone by the time an old
 * invoice is checked.
 *
 * <p>A chain ends at a self-issued root, or at a CA certificate whose issuer
 * is left out: DigiCert sends its root cross-signed by an older one. That copy
 * is not stored, as the validator's trust store holds the root itself, and
 * pyHanko, finding the copy by key first, refused the root's OCSP answers. A
 * signer or timestamp responder without its issuer is a broken chain.
 */
class ValidationData {

    private static final COSName DSS = COSName.getPDFName("DSS");
    private static final COSName CERTS = COSName.getPDFName("Certs");
    private static final COSName OCSPS = COSName.getPDFName("OCSPs");

    private final OcspClient ocsp;

    ValidationData(OcspClient ocsp) {
        this.ocsp = ocsp;
    }

    /** {@code pdf} with the data for its last signature; throws when an answer is missing. */
    byte[] embed(byte[] pdf) throws Exception {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            List<X509Certificate> certificates = certificates(document.getLastSignatureDictionary().getContents(pdf));
            List<byte[]> stored = new ArrayList<>();
            List<byte[]> answers = new ArrayList<>();
            for (X509Certificate certificate : certificates) {
                Optional<X509Certificate> issuer = issuerOf(certificate, certificates);
                if (issuer.isPresent()) {
                    stored.add(certificate.getEncoded());
                    answers.add(ocsp.status(certificate, issuer.get()).getEncoded());
                } else if (selfIssued(certificate)) {
                    stored.add(certificate.getEncoded());
                } else if (!isAuthority(certificate)) {
                    throw new IllegalStateException("No issuer for " + certificate.getSubjectX500Principal()
                            + " among the signature's certificates");
                }
            }

            COSDictionary store = new COSDictionary();
            store.setItem(CERTS, streams(document, stored));
            store.setItem(OCSPS, streams(document, answers));
            PDDocumentCatalog catalog = document.getDocumentCatalog();
            catalog.getCOSObject().setItem(DSS, store);

            // PDFBox tracks the catalog's change itself; naming it as well wrote it twice.
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.saveIncremental(output);
            return output.toByteArray();
        }
    }

    /** The signature's certificates and its timestamp's, each once. */
    private static List<X509Certificate> certificates(byte[] contents) throws Exception {
        CMSSignedData signed;
        // The placeholder is zero padded past the signature, so read only its first object.
        try (ASN1InputStream input = new ASN1InputStream(contents)) {
            signed = new CMSSignedData(ContentInfo.getInstance(input.readObject()));
        }
        Set<X509CertificateHolder> holders = new LinkedHashSet<>(signed.getCertificates().getMatches(null));
        SignerInformation signer = signed.getSignerInfos().iterator().next();
        if (signer.getUnsignedAttributes() != null) {
            Attribute timestamp = signer.getUnsignedAttributes().get(PKCSObjectIdentifiers.id_aa_signatureTimeStampToken);
            if (timestamp != null) {
                TimeStampToken token = new TimeStampToken(
                        ContentInfo.getInstance(timestamp.getAttrValues().getObjectAt(0)));
                holders.addAll(token.getCertificates().getMatches(null));
            }
        }
        JcaX509CertificateConverter converter = new JcaX509CertificateConverter();
        List<X509Certificate> certificates = new ArrayList<>();
        for (X509CertificateHolder holder : holders) {
            certificates.add(converter.getCertificate(holder));
        }
        return certificates;
    }

    private static boolean isAuthority(X509Certificate certificate) {
        return certificate.getBasicConstraints() != -1;
    }

    private static boolean selfIssued(X509Certificate certificate) {
        return certificate.getSubjectX500Principal().equals(certificate.getIssuerX500Principal());
    }

    /**
     * The certificate that signed {@code certificate}, unless it issued itself:
     * a root's cross-signed twin has its name and key, but is not its issuer.
     */
    private static Optional<X509Certificate> issuerOf(X509Certificate certificate, List<X509Certificate> candidates) {
        if (selfIssued(certificate)) {
            return Optional.empty();
        }
        for (X509Certificate candidate : candidates) {
            if (candidate.getSubjectX500Principal().equals(certificate.getIssuerX500Principal())) {
                try {
                    certificate.verify(candidate.getPublicKey());
                    return Optional.of(candidate);
                } catch (Exception notThisOne) {
                    // Same name, another key: keep looking.
                }
            }
        }
        return Optional.empty();
    }

    private static COSArray streams(PDDocument document, List<byte[]> contents) throws Exception {
        COSArray array = new COSArray();
        for (byte[] content : contents) {
            COSStream stream = document.getDocument().createCOSStream();
            try (OutputStream output = stream.createOutputStream()) {
                output.write(content);
            }
            array.add(stream);
        }
        return array;
    }
}
