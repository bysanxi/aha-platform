package com.kitaha.platform.iam.auth.session;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.math.BigInteger;
import java.net.URI;
import java.security.*;
import java.security.spec.*;
import java.time.Clock;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Objects;

import static java.nio.charset.StandardCharsets.US_ASCII;

/** Restricted DPoP profile for the desktop protocol. All expected fields come from trusted server state. */
final class InstallationProof {
    static final String CLIENT = "aha-stock-desktop";
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final Base64.Encoder URL = Base64.getUrlEncoder().withoutPadding();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final long SKEW = 60;
    private final Clock clock;
    private final Challenges challenges;
    private final String origin;

    interface Challenges {
        String issue();
        boolean consume(String nonce, String thumbprint, String jti);
    }

    enum Action {
        PREPARE("/et/system/web/system/auth/desktop/token"),
        COMMIT("/et/system/web/system/auth/desktop/commit"),
        STATUS("/et/system/web/system/auth/desktop/status"),
        CANCEL("/et/system/web/system/auth/desktop/cancel"),
        REFRESH("/iam/token/device/refresh");

        final String path;
        Action(String path) { this.path = path; }
    }

    record Binding(Action action, String operationId, String ref, String digest, String thumbprint) {
        Binding {
            Objects.requireNonNull(action);
            decode(operationId, 32);
            if (action == Action.PREPARE) require(ref == null);
            else decode(ref, 32);
            require(digest != null && digest.matches("[0-9a-f]{64}"));
            require(thumbprint != null && thumbprint.matches("[0-9a-f]{64}"));
        }
        @Override public String toString() { return "[proof binding]"; }
    }

    static final class InvalidProof extends RuntimeException {
        InvalidProof() { super("PROOF_INVALID", null, false, false); }
    }

    static final URI LOCAL_API = URI.create("http://127.0.0.1");

    InstallationProof(Clock clock, Challenges challenges, URI origin) {
        this.clock = Objects.requireNonNull(clock);
        this.challenges = Objects.requireNonNull(challenges);
        boolean local = LOCAL_API.toASCIIString().equals(origin.toASCIIString());
        if ((!local && !"https".equals(origin.getScheme())) || origin.getHost() == null || origin.getRawUserInfo() != null
                || origin.getPort() == 0 || origin.getPort() > 65535 || !origin.getRawPath().isEmpty() || origin.getRawQuery() != null || origin.getRawFragment() != null)
            throw new IllegalArgumentException("Invalid desktop gateway origin");
        this.origin = origin.toASCIIString();
    }

    String challenge() { return challenges.issue(); }

    /** Only refresh needs a separate public key for recovery of a lost response. */
    PublicKey verify(String compact, Binding binding) {
        return verify(compact, binding, null);
    }

    PublicKey verify(String compact, Binding binding, String stagedDigest) {
        require((binding.action == Action.COMMIT) == (stagedDigest != null));
        require(compact != null && compact.length() <= 4096);
        String[] parts = compact.split("\\.", -1);
        require(parts.length == 3);
        String nonce;
        String jti;
        PublicKey recoveryKey;
        try {
            JsonNode header = object(parts[0]);
            require(header.size() == 3 && "dpop+jwt".equals(field(header, "typ")) && "ES256".equals(field(header, "alg")));
            JsonNode jwk = header.path("jwk");
            require(jwk.isObject() && jwk.size() == 4 && "EC".equals(field(jwk, "kty")) && "P-256".equals(field(jwk, "crv")));
            String x = field(jwk, "x"), y = field(jwk, "y");
            byte[] xb = decode(x, 32), yb = decode(y, 32);
            String fingerprint = digest("{\"crv\":\"P-256\",\"kty\":\"EC\",\"x\":\"" + x + "\",\"y\":\"" + y + "\"}");
            require(fingerprint.equals(binding.thumbprint));
            AlgorithmParameters parameters = AlgorithmParameters.getInstance("EC");
            parameters.init(new ECGenParameterSpec("secp256r1"));
            ECPoint point = new ECPoint(new BigInteger(1, xb), new BigInteger(1, yb));
            var spec = new ECPublicKeySpec(point, parameters.getParameterSpec(ECParameterSpec.class));
            Signature signature = Signature.getInstance("SHA256withECDSAinP1363Format");
            signature.initVerify(KeyFactory.getInstance("EC").generatePublic(spec));
            signature.update((parts[0] + "." + parts[1]).getBytes(US_ASCII));
            require(signature.verify(decode(parts[2], 64)));

            JsonNode claims = object(parts[1]);
            require("POST".equals(field(claims, "htm")) && (origin + binding.action.path).equals(field(claims, "htu")));
            require(CLIENT.equals(field(claims, "clientId")) && binding.operationId.equals(field(claims, "operationId")));
            if (binding.ref == null) require(!claims.has("sessionRef"));
            else require(binding.ref.equals(field(claims, "sessionRef")));
            boolean refresh = binding.action == Action.REFRESH;
            if (stagedDigest != null) require(stagedDigest.equals(field(claims, "stagedDigest")));
            require(claims.size() == (refresh || stagedDigest != null ? 10 : binding.ref == null ? 8 : 9));
            String digestField = refresh ? "refreshDigest" : "authorizationDigest";
            require(binding.digest.equals(HexFormat.of().formatHex(decode(field(claims, digestField), 32))));
            long now = clock.instant().getEpochSecond();
            JsonNode issued = claims.path("iat");
            require(issued.isIntegralNumber() && issued.canConvertToLong()
                    && issued.longValue() >= now - SKEW && issued.longValue() <= now + SKEW);
            nonce = field(claims, "nonce");
            jti = field(claims, "jti");
            decode(nonce, 32);
            decode(jti, 32);
            recoveryKey = refresh ? recoveryKey(claims.path("recoveryJwk")) : null;
        } catch (IOException | GeneralSecurityException | IllegalArgumentException e) {
            throw new InvalidProof();
        }
        // Redis failures must not be mistaken for an invalid identity.
        require(challenges.consume(nonce, binding.thumbprint, jti));
        return recoveryKey;
    }

    private static PublicKey recoveryKey(JsonNode jwk) throws GeneralSecurityException {
        require(jwk.isObject() && jwk.size() == 3 && "RSA".equals(field(jwk, "kty")) && "AQAB".equals(field(jwk, "e")));
        BigInteger modulus = new BigInteger(1, decode(field(jwk, "n"), 384));
        require(modulus.bitLength() == 3072 && modulus.testBit(0));
        return KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(modulus, BigInteger.valueOf(65537)));
    }

    private static JsonNode object(String value) throws IOException {
        JsonNode result = JSON.readTree(decode(value, -1));
        require(result != null && result.isObject());
        return result;
    }

    private static String field(JsonNode object, String key) {
        JsonNode value = object.path(key);
        require(value.isTextual());
        return value.textValue();
    }

    static String randomId() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return URL.encodeToString(bytes);
    }

    static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(US_ASCII)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static byte[] decode(String value, int size) {
        require(value != null && !value.isEmpty() && value.length() <= 4096 && value.matches("[A-Za-z0-9_-]+"));
        try {
            byte[] data = Base64.getUrlDecoder().decode(value);
            require((size < 0 || size == data.length) && URL.encodeToString(data).equals(value));
            return data;
        } catch (IllegalArgumentException e) {
            throw new InvalidProof();
        }
    }

    private static void require(boolean condition) {
        if (!condition) throw new InvalidProof();
    }
}
