package com.bms.support;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import com.bms.signing.SigningKey;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.bouncycastle.asn1.ASN1ObjectIdentifier;
import org.bouncycastle.asn1.nist.NISTObjectIdentifiers;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.AccessDescription;
import org.bouncycastle.asn1.x509.AlgorithmIdentifier;
import org.bouncycastle.asn1.x509.AuthorityInformationAccess;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.ExtendedKeyUsage;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.KeyPurposeId;
import org.bouncycastle.asn1.x509.KeyUsage;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.jcajce.JcaCertStore;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509CertificateHolder;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.cert.ocsp.BasicOCSPRespBuilder;
import org.bouncycastle.cert.ocsp.CertificateStatus;
import org.bouncycastle.cert.ocsp.OCSPReq;
import org.bouncycastle.cert.ocsp.OCSPResp;
import org.bouncycastle.cert.ocsp.OCSPRespBuilder;
import org.bouncycastle.cert.ocsp.Req;
import org.bouncycastle.cert.ocsp.RespID;
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoGeneratorBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder;
import org.bouncycastle.tsp.TSPAlgorithms;
import org.bouncycastle.tsp.TimeStampRequest;
import org.bouncycastle.tsp.TimeStampResponseGenerator;
import org.bouncycastle.tsp.TimeStampTokenGenerator;

/**
 * A certificate authority on a local port, standing in for the real ones: a
 * root, an RFC 3161 timestamp authority it issued ({@code /tsa}), and an OCSP
 * responder ({@code /ocsp}) that finds every certificate good. The root also
 * issues signing keys, whose certificates name that responder.
 */
public final class StandInAuthority implements AutoCloseable {

    private static final ASN1ObjectIdentifier POLICY = new ASN1ObjectIdentifier("1.3.6.1.4.1.99999.1");
    private static final X500Name ROOT = new X500Name("CN=Stand-in Root");

    private final HttpServer server;
    private final AtomicLong serial = new AtomicLong(1);
    private final KeyPair rootPair = keyPair();
    private final X509Certificate root;
    private final KeyPair tsaPair = keyPair();
    private final X509Certificate tsa;

    private StandInAuthority() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/tsa", exchange -> answer(exchange, this::timestamp, "application/timestamp-reply"));
        server.createContext("/ocsp", exchange -> answer(exchange, this::ocsp, "application/ocsp-response"));
        server.start();

        root = certificate(ROOT, rootPair.getPublic(), builder -> {
            builder.addExtension(Extension.basicConstraints, true, new BasicConstraints(true));
            builder.addExtension(Extension.keyUsage, true, new KeyUsage(KeyUsage.keyCertSign | KeyUsage.cRLSign));
        });
        tsa = certificate(new X500Name("CN=Stand-in Timestamp Authority"), tsaPair.getPublic(), builder -> {
            builder.addExtension(Extension.extendedKeyUsage, true,
                    new ExtendedKeyUsage(KeyPurposeId.id_kp_timeStamping));
            builder.addExtension(Extension.authorityInfoAccess, false, ocspAt(ocspUrl()));
        });
    }

    public static StandInAuthority start() {
        try {
            return new StandInAuthority();
        } catch (Exception exception) {
            throw new IllegalStateException("The stand-in authority did not start", exception);
        }
    }

    public String url() {
        return base() + "/tsa";
    }

    public String ocspUrl() {
        return base() + "/ocsp";
    }

    public X509Certificate root() {
        return root;
    }

    public X509Certificate certificate() {
        return tsa;
    }

    /** A signing key the root vouches for, whose certificate sends a validator to {@code ocspUrl}. */
    public SigningKey issue(String holder, String ocspUrl) {
        KeyPair pair = keyPair();
        try {
            X509Certificate certificate = certificate(new X500Name("CN=" + holder), pair.getPublic(), builder -> {
                builder.addExtension(Extension.keyUsage, true,
                        new KeyUsage(KeyUsage.digitalSignature | KeyUsage.nonRepudiation));
                builder.addExtension(Extension.authorityInfoAccess, false, ocspAt(ocspUrl));
            });
            return new SigningKey(pair.getPrivate(), List.of(certificate, root));
        } catch (Exception exception) {
            throw new IllegalStateException("The stand-in root could not issue a key", exception);
        }
    }

    /**
     * The root's name and key in a certificate an older root signed, and which
     * that older root leaves out, as DigiCert sends its root.
     */
    public X509Certificate crossSignedRoot() throws Exception {
        KeyPair older = keyPair();
        Instant now = Instant.now();
        JcaX509v3CertificateBuilder builder = new JcaX509v3CertificateBuilder(new X500Name("CN=Stand-in Older Root"),
                BigInteger.valueOf(serial.incrementAndGet()), Date.from(now.minus(Duration.ofDays(1))),
                Date.from(now.plus(Duration.ofDays(365))), ROOT, rootPair.getPublic());
        builder.addExtension(Extension.basicConstraints, true, new BasicConstraints(true));
        return new JcaX509CertificateConverter().getCertificate(
                builder.build(new JcaContentSignerBuilder("SHA256withRSA").build(older.getPrivate())));
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private String base() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private interface Responder {
        byte[] reply(byte[] request) throws Exception;
    }

    private static void answer(HttpExchange exchange, Responder responder, String contentType) throws IOException {
        try (InputStream body = exchange.getRequestBody(); OutputStream out = exchange.getResponseBody()) {
            byte[] reply = responder.reply(body.readAllBytes());
            exchange.getResponseHeaders().add("Content-Type", contentType);
            exchange.sendResponseHeaders(200, reply.length);
            out.write(reply);
        } catch (Exception exception) {
            exchange.sendResponseHeaders(500, -1);
        }
    }

    private byte[] timestamp(byte[] body) throws Exception {
        TimeStampTokenGenerator tokens = new TimeStampTokenGenerator(
                new JcaSimpleSignerInfoGeneratorBuilder().build("SHA256withRSA", tsaPair.getPrivate(), tsa),
                new JcaDigestCalculatorProviderBuilder().build()
                        .get(new AlgorithmIdentifier(NISTObjectIdentifiers.id_sha256)),
                POLICY);
        tokens.addCertificates(new JcaCertStore(List.of(tsa, root)));
        return new TimeStampResponseGenerator(tokens, TSPAlgorithms.ALLOWED)
                .generate(new TimeStampRequest(body), BigInteger.valueOf(serial.incrementAndGet()), new Date())
                .getEncoded();
    }

    /** The root answers for itself, as a CA may: every certificate asked about is good. */
    private byte[] ocsp(byte[] body) throws Exception {
        BasicOCSPRespBuilder builder = new BasicOCSPRespBuilder(new RespID(ROOT));
        for (Req request : new OCSPReq(body).getRequestList()) {
            builder.addResponse(request.getCertID(), CertificateStatus.GOOD);
        }
        return new OCSPRespBuilder().build(OCSPRespBuilder.SUCCESSFUL, builder.build(
                new JcaContentSignerBuilder("SHA256withRSA").build(rootPair.getPrivate()),
                new X509CertificateHolder[] {new JcaX509CertificateHolder(root)}, new Date())).getEncoded();
    }

    private interface Extensions {
        void add(JcaX509v3CertificateBuilder builder) throws Exception;
    }

    /** A certificate the root signs, valid from yesterday for a year. */
    private X509Certificate certificate(X500Name subject, PublicKey key, Extensions extensions) throws Exception {
        Instant now = Instant.now();
        JcaX509v3CertificateBuilder builder = new JcaX509v3CertificateBuilder(ROOT,
                BigInteger.valueOf(serial.incrementAndGet()), Date.from(now.minus(Duration.ofDays(1))),
                Date.from(now.plus(Duration.ofDays(365))), subject, key);
        extensions.add(builder);
        return new JcaX509CertificateConverter().getCertificate(
                builder.build(new JcaContentSignerBuilder("SHA256withRSA").build(rootPair.getPrivate())));
    }

    private static AuthorityInformationAccess ocspAt(String url) {
        return new AuthorityInformationAccess(new AccessDescription(AccessDescription.id_ad_ocsp,
                new GeneralName(GeneralName.uniformResourceIdentifier, url)));
    }

    private static KeyPair keyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }
}
