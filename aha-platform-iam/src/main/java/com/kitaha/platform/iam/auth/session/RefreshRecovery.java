package com.kitaha.platform.iam.auth.session;

import org.springframework.data.redis.core.StringRedisTemplate;

import javax.crypto.Cipher;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;
import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.security.spec.MGF1ParameterSpec;
import java.time.Duration;
import java.util.Base64;
import java.util.Objects;

import static java.nio.charset.StandardCharsets.US_ASCII;
import static com.kitaha.platform.iam.auth.session.InstallationProof.digest;

/**
 * Cache only the encrypted successor of a refresh. Index by the successor digest,
 * never the operation alone. A concurrent loser cannot overwrite the winner.
 */
final class RefreshRecovery {
    private final StringRedisTemplate redis;
    private final String prefix;
    private final Duration lifetime;

    RefreshRecovery(StringRedisTemplate redis, String scope, DeviceSessions.Policy policy) {
        if (scope == null || !scope.matches("[A-Za-z0-9_-]{1,96}")) throw new IllegalArgumentException();
        this.redis = Objects.requireNonNull(redis);
        this.prefix = "aha:iam:device:recovery:" + scope + ":";
        lifetime = Duration.ofSeconds(policy.recovery());
    }

    void stage(String refresh, PublicKey key, String operationId, String ref) {
        try {
            var cipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
            var binding = new PSource.PSpecified((operationId + "." + ref).getBytes(US_ASCII));
            cipher.init(Cipher.ENCRYPT_MODE, key, new OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, binding));
            String ciphertext = Base64.getUrlEncoder().withoutPadding().encodeToString(cipher.doFinal(refresh.getBytes(US_ASCII)));
            if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(index(digest(refresh), key), ciphertext, lifetime)))
                throw new IllegalStateException("Cannot stage recovery");
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Cannot encrypt recovery");
        }
    }

    String encrypted(String successorDigest, PublicKey key) {
        return redis.opsForValue().get(index(successorDigest, key));
    }

    private String index(String successorDigest, PublicKey key) {
        return prefix + digest(successorDigest + "." + Base64.getUrlEncoder().encodeToString(key.getEncoded()));
    }
}
