package com.kitaha.platform.iam.auth.session;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.MapPropertySource;
import java.util.Map;

import java.math.BigInteger;
import java.net.URI;
import java.security.*;
import java.security.interfaces.ECPublicKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.time.*;
import java.util.Base64;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Set;

import static com.kitaha.platform.iam.auth.session.InstallationProof.*;
import static com.kitaha.platform.iam.auth.session.InstallationProof.Action.*;
import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.junit.jupiter.api.Assertions.*;

class InstallationProofTest {
    static final URI ORIGIN = URI.create("https://gateway.example.test");
    static final ObjectMapper JSON = new ObjectMapper();
    static final Clock CLOCK = Clock.fixed(Instant.ofEpochSecond(1800000000), ZoneOffset.UTC);
    static final String AUTH = digest("test-code");

    static class Desktop {
        final URI origin;
        final KeyPair signing;
        final ObjectNode header = JSON.createObjectNode();
        final String jkt;

        Desktop() throws GeneralSecurityException { this(ORIGIN); }

        Desktop(URI origin) throws GeneralSecurityException {
            this.origin = origin;
            KeyPairGenerator gen = KeyPairGenerator.getInstance("EC");
            gen.initialize(new ECGenParameterSpec("secp256r1"));
            signing = gen.generateKeyPair();
            var point = ((ECPublicKey) signing.getPublic()).getW();
            var jwk = header.put("typ", "dpop+jwt").put("alg", "ES256").putObject("jwk");
            jwk.put("crv", "P-256").put("kty", "EC").put("x", unsigned(point.getAffineX(), 32))
                    .put("y", unsigned(point.getAffineY(), 32));
            jkt = digest(jwk.toString());
        }

        ObjectNode claims(Binding binding, String nonce) {
            var claims = JSON.createObjectNode().put("htm", "POST").put("htu", origin + binding.action().path)
                    .put("iat", CLOCK.instant().getEpochSecond()).put("nonce", nonce).put("jti", randomId())
                    .put("operationId", binding.operationId()).put("clientId", CLIENT);
            if (binding.ref() != null) claims.put("sessionRef", binding.ref());
            claims.put(binding.action() == REFRESH ? "refreshDigest" : "authorizationDigest",
                    encode(HexFormat.of().parseHex(binding.digest())));
            return claims;
        }

        String refresh(Binding binding, String nonce, KeyPair key) throws Exception {
            var claims = claims(binding, nonce);
            var pub = (RSAPublicKey) key.getPublic();
            claims.putObject("recoveryJwk").put("kty", "RSA").put("n", unsigned(pub.getModulus(), 384)).put("e", "AQAB");
            return sign(claims);
        }

        String sign(ObjectNode claims) throws Exception { return signRaw(header.toString(), claims.toString()); }

        String signRaw(String header, String claims) throws Exception {
            Signature signature = Signature.getInstance("SHA256withECDSAinP1363Format");
            signature.initSign(signing.getPrivate());
            String data = encode(header.getBytes(US_ASCII)) + "." + encode(claims.getBytes(US_ASCII));
            signature.update(data.getBytes(US_ASCII));
            return data + "." + encode(signature.sign());
        }

        private static String unsigned(BigInteger n, int size) {
            byte[] result = new byte[size], bytes = n.toByteArray();
            int count = Math.min(size, bytes.length);
            System.arraycopy(bytes, bytes.length - count, result, size - count, count);
            return encode(result);
        }
    }

    static String encode(byte[] value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }

    private final Desktop device = new Desktop();
    private final Binding binding = new Binding(PREPARE, randomId(), null, AUTH, device.jkt);
    private final Challenges challenges = new Challenges() {
        final Set<String> issued = new HashSet<>(), used = new HashSet<>();
        @Override public String issue() {
            String nonce = randomId();
            issued.add(nonce);
            return nonce;
        }
        @Override public boolean consume(String nonce, String thumbprint, String jti) {
            return issued.contains(nonce) && used.add(jti) && issued.remove(nonce);
        }
    };
    private final InstallationProof verifier = new InstallationProof(CLOCK, challenges, ORIGIN);

    InstallationProofTest() throws Exception {}

    @Test
    void validSignatureCannotBeReused() throws Exception {
        var data = device.claims(binding, verifier.challenge());
        String signed = device.sign(data);
        assertNull(verifier.verify(signed, binding));
        assertThrows(InvalidProof.class, () -> verifier.verify(signed, binding));
        data.put("nonce", verifier.challenge());
        assertThrows(InvalidProof.class, () -> verifier.verify(device.sign(data), binding));
    }

    @Test
    void rejectWrongInstallationTamperedSignatureAndUnissuedNonce() throws Exception {
        var data = device.claims(binding, verifier.challenge());
        String proof = device.sign(data);
        var other = new Desktop();
        assertThrows(InvalidProof.class, () -> verifier.verify(other.sign(data), binding));
        String tampered = proof.substring(0, proof.lastIndexOf('.') + 1) + encode(new byte[64]);
        assertThrows(InvalidProof.class, () -> verifier.verify(tampered, binding));
        assertThrows(InvalidProof.class, () -> verifier.verify(device.sign(data.put("nonce", randomId())), binding));
        assertNull(verifier.verify(proof, binding));
    }

    @Test
    void rejectWrongExternalTargetMethodClientGrantAndTime() throws Exception {
        var data = device.claims(binding, verifier.challenge());
        for (var field : new String[]{"htm", "htu", "clientId", "operationId", "authorizationDigest", "jti", "iat"}) {
            var wrong = data.deepCopy().put(field, "wrong");
            assertThrows(InvalidProof.class, () -> verifier.verify(device.sign(wrong), binding), field);
        }
        for (long skew : new long[]{-61, 61, Long.MAX_VALUE}) {
            var wrong = data.deepCopy().put("iat", CLOCK.instant().getEpochSecond() + skew);
            assertThrows(InvalidProof.class, () -> verifier.verify(device.sign(wrong), binding));
        }
        assertNull(verifier.verify(device.sign(data), binding));
    }

    @Test
    void commitRequiresMatchingTargetAndStagedDigest() throws Exception {
        var commit = new Binding(COMMIT, randomId(), randomId(), AUTH, device.jkt);
        String staged = randomId();
        var data = device.claims(commit, verifier.challenge()).put("stagedDigest", staged);
        assertThrows(InvalidProof.class, () -> verifier.verify(device.sign(data), commit, randomId()));
        assertThrows(InvalidProof.class, () -> verifier.verify(device.sign(data.deepCopy().put("sessionRef", randomId())), commit, staged));
        assertNull(verifier.verify(device.sign(data), commit, staged));
    }

    @Test
    void rejectDuplicatePrivateOrAmbiguousInputAndDoNotEchoSecrets() throws Exception {
        var data = device.claims(binding, verifier.challenge());
        var header = device.header.deepCopy();
        ((ObjectNode) header.get("jwk")).put("d", "sensitive");
        String[] invalid = {"sensitive", "a.b.c", "X".repeat(4097), device.signRaw(header.toString(), data.toString()),
                device.signRaw(device.header.toString(), "{\"htm\":\"POST\"," + data.toString().substring(1)),
                device.signRaw(device.header.deepCopy().put("alg", "none").toString(), data.toString())};
        for (String proof : invalid) {
            var error = assertThrows(InvalidProof.class, () -> verifier.verify(proof, binding));
            assertEquals("PROOF_INVALID", error.getMessage());
            assertNull(error.getCause());
        }
    }

    @Test
    void deploymentOriginDependsOnlyOnExplicitConfiguration() {
        var env = new StandardEnvironment();
        for (String[] profiles : new String[][]{{}, {"local"}, {"prod"}, {"local", "prod"}}) {
            env.setActiveProfiles(profiles);
            for (String value : new String[]{"", "  ", LOCAL_API.toString(), ORIGIN.toString()}) {
                env.getPropertySources().addFirst(new MapPropertySource("origin", Map.of("extend.public-api-origin", value)));
                assertEquals(value.isBlank() ? null : URI.create(value), SessionProtocol.deploymentOrigin(env));
            }
            for (String value : new String[]{"http://localhost", "http://127.0.0.1:80", "http://127.0.0.1/",
                    "http://127.0.0.1:15000", "http://192.168.1.2", "http://example.test"}) {
                env.getPropertySources().addFirst(new MapPropertySource("origin", Map.of("extend.public-api-origin", value)));
                assertThrows(IllegalArgumentException.class, () -> SessionProtocol.deploymentOrigin(env), value);
            }
        }
    }

    @Test
    void configuredLoopbackVerifiesOnlyItsOwnSignedTarget() throws Exception {
        var env = new StandardEnvironment();
        env.getPropertySources().addFirst(new MapPropertySource("origin", Map.of("extend.public-api-origin", "http://127.0.0.1")));
        var local = new InstallationProof(CLOCK, challenges, SessionProtocol.deploymentOrigin(env));
        var client = new Desktop(LOCAL_API);
        var request = new Binding(PREPARE, randomId(), null, AUTH, client.jkt);
        var claims = client.claims(request, local.challenge());
        String signed = client.sign(claims);
        assertThrows(InvalidProof.class, () -> verifier.verify(signed, request));
        assertNull(local.verify(signed, request));
    }

    @Test
    void commonScopeDependsOnNamespaceAndLoginTypeOnly() {
        var env = new StandardEnvironment();
        var props = new com.kitaha.framework.security.configuration.SecurityExtProperties();
        env.getPropertySources().addFirst(new MapPropertySource("discovery", Map.of(
                "spring.cloud.nacos.discovery.namespace", "stock-dev", "spring.application.name", "iam")));
        props.setEnvironment(env);
        String first = props.getServer().getDeviceSessionScope();
        assertTrue(first.matches("[0-9a-f]{64}"));
        env.getPropertySources().addFirst(new MapPropertySource("service", Map.of("spring.application.name", "system")));
        props.setEnvironment(env);
        assertEquals(first, props.getServer().getDeviceSessionScope());
        env.getPropertySources().addFirst(new MapPropertySource("namespace", Map.of("spring.cloud.nacos.discovery.namespace", "stock-prod")));
        props.setEnvironment(env);
        assertNotEquals(first, props.getServer().getDeviceSessionScope());
        assertNotEquals(first, com.kitaha.framework.security.configuration.ManagedDeviceAccess.scope("stock-dev", "other-login"));
    }

    @Test
    void rejectUntrustedOrigins() {
        for (String origin : new String[]{"http://localhost:5173", "http://127.0.0.1:15000", "http://127.0.0.1:80", "http://localhost:5174", "http://127.0.0.1:5173",
                "http://localhost:5173/path", "http://localhost:5173/", "http://gateway.example.test", "https://a@b", "https://a/path", "https://a?x=1"}) {
            assertThrows(IllegalArgumentException.class, () -> new InstallationProof(CLOCK, challenges, URI.create(origin)));
        }
    }
}
