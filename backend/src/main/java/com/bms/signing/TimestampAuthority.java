package com.bms.signing;

import java.math.BigInteger;
import java.net.URI;
import java.security.MessageDigest;
import java.security.SecureRandom;

import org.bouncycastle.tsp.TSPAlgorithms;
import org.bouncycastle.tsp.TSPException;
import org.bouncycastle.tsp.TimeStampRequest;
import org.bouncycastle.tsp.TimeStampRequestGenerator;
import org.bouncycastle.tsp.TimeStampResponse;
import org.bouncycastle.tsp.TimeStampToken;

/**
 * An outside RFC 3161 timestamp authority, which vouches that a signature
 * existed at a time: once the signing certificate has expired, the timestamp
 * still proves the signature was made while it was valid.
 */
public class TimestampAuthority {

    private final URI url;
    private final SecureRandom random = new SecureRandom();

    public TimestampAuthority(URI url) {
        this.url = url;
    }

    /** A token over the SHA-256 digest of {@code signature}, carrying the authority's certificate. */
    public TimeStampToken stamp(byte[] signature) throws Exception {
        TimeStampRequestGenerator generator = new TimeStampRequestGenerator();
        generator.setCertReq(true);
        TimeStampRequest request = generator.generate(TSPAlgorithms.SHA256,
                MessageDigest.getInstance("SHA-256").digest(signature), new BigInteger(64, random));

        TimeStampResponse response = new TimeStampResponse(Http.post(url, "application/timestamp-query",
                request.getEncoded(), "timestamp authority"));
        response.validate(request);
        if (response.getTimeStampToken() == null) {
            throw new TSPException("The timestamp authority refused: " + response.getStatusString());
        }
        return response.getTimeStampToken();
    }
}
