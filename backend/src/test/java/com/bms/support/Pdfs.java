package com.bms.support;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.math.BigInteger;
import java.security.MessageDigest;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.interactive.digitalsignature.PDSignature;
import org.apache.pdfbox.text.PDFTextStripper;
import org.bouncycastle.asn1.ASN1InputStream;
import org.bouncycastle.asn1.cms.Attribute;
import org.bouncycastle.asn1.cms.ContentInfo;
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers;
import org.bouncycastle.cert.ocsp.BasicOCSPResp;
import org.bouncycastle.cert.ocsp.CertificateStatus;
import org.bouncycastle.cert.ocsp.OCSPResp;
import org.bouncycastle.cert.ocsp.SingleResp;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.SignerInformation;
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder;
import org.bouncycastle.tsp.TimeStampToken;

/**
 * Reads a rendered PDF back: its words, since a template that resolved no
 * messages would still be a valid PDF, and its signatures, the way a PDF reader
 * checks them.
 */
public final class Pdfs {

    private Pdfs() {
    }

    public static String text(byte[] pdf) throws Exception {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(document);
        }
    }

    public static List<PDSignature> signatures(byte[] pdf) throws Exception {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return document.getSignatureDictionaries();
        }
    }

    /** The signer over {@code content}, the bytes the signature's byte range covers. */
    public static SignerInformation signerOf(PDSignature signature, byte[] pdf, byte[] content) throws Exception {
        // The placeholder is zero padded past the signature, so read only its first object.
        ContentInfo info;
        try (ASN1InputStream input = new ASN1InputStream(signature.getContents(pdf))) {
            info = ContentInfo.getInstance(input.readObject());
        }
        CMSSignedData data = new CMSSignedData(new CMSProcessableByteArray(content), info);
        return data.getSignerInfos().getSigners().iterator().next();
    }

    public static SignerInformation signerOf(PDSignature signature, byte[] pdf) throws Exception {
        return signerOf(signature, pdf, signature.getSignedContent(pdf));
    }

    /** The signer of the document's first signature. */
    public static SignerInformation signerOf(byte[] pdf) throws Exception {
        return signerOf(signatures(pdf).getFirst(), pdf);
    }

    public static boolean verifies(SignerInformation signer, X509Certificate certificate) throws Exception {
        return signer.verify(new JcaSimpleSignerInfoVerifierBuilder().build(certificate));
    }

    /** A document security store: the certificates and OCSP answers a validator reads offline. */
    public record ValidationData(List<X509Certificate> certificates, List<OCSPResp> ocspAnswers) {

        /** The serial each answer is about, once checked successful and good. */
        public List<BigInteger> goodSerials() throws Exception {
            List<BigInteger> serials = new ArrayList<>();
            for (OCSPResp answer : ocspAnswers) {
                SingleResp single = ((BasicOCSPResp) answer.getResponseObject()).getResponses()[0];
                if (answer.getStatus() != OCSPResp.SUCCESSFUL || single.getCertStatus() != CertificateStatus.GOOD) {
                    throw new AssertionError("Not a good answer for " + single.getCertID().getSerialNumber());
                }
                serials.add(single.getCertID().getSerialNumber());
            }
            return serials;
        }
    }

    /** The document's security store (PAdES B-LT), if it has one. */
    public static Optional<ValidationData> validationData(byte[] pdf) throws Exception {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            COSDictionary store = document.getDocumentCatalog().getCOSObject().getCOSDictionary(COSName.getPDFName("DSS"));
            if (store == null) {
                return Optional.empty();
            }
            CertificateFactory factory = CertificateFactory.getInstance("X.509");
            List<X509Certificate> certificates = new ArrayList<>();
            for (byte[] encoded : streams(store, "Certs")) {
                certificates.add((X509Certificate) factory.generateCertificate(new ByteArrayInputStream(encoded)));
            }
            List<OCSPResp> answers = new ArrayList<>();
            for (byte[] encoded : streams(store, "OCSPs")) {
                answers.add(new OCSPResp(encoded));
            }
            return Optional.of(new ValidationData(certificates, answers));
        }
    }

    private static List<byte[]> streams(COSDictionary store, String key) throws Exception {
        List<byte[]> contents = new ArrayList<>();
        COSArray array = store.getCOSArray(COSName.getPDFName(key));
        if (array != null) {
            for (int i = 0; i < array.size(); i++) {
                try (InputStream input = ((COSStream) array.getObject(i)).createInputStream()) {
                    contents.add(input.readAllBytes());
                }
            }
        }
        return contents;
    }

    /** The signature's timestamp token, if it carries one, as a validator reads it. */
    public static Optional<TimeStampToken> timestampOf(SignerInformation signer) throws Exception {
        if (signer.getUnsignedAttributes() == null) {
            return Optional.empty();
        }
        Attribute attribute = signer.getUnsignedAttributes().get(PKCSObjectIdentifiers.id_aa_signatureTimeStampToken);
        if (attribute == null) {
            return Optional.empty();
        }
        ContentInfo token = ContentInfo.getInstance(attribute.getAttrValues().getObjectAt(0));
        return Optional.of(new TimeStampToken(token));
    }

    /**
     * Whether {@code token} is signed by {@code authority} and stamps this
     * signer's signature value, the two checks a validator makes for B-T.
     */
    public static boolean stamps(TimeStampToken token, SignerInformation signer, X509Certificate authority)
            throws Exception {
        token.validate(new JcaSimpleSignerInfoVerifierBuilder().build(authority));
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(signer.getSignature());
        return Arrays.equals(token.getTimeStampInfo().getMessageImprintDigest(), digest);
    }
}
