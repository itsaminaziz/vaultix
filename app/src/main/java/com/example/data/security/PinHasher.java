package com.example.data.security;

import com.example.domain.exception.InvalidPatternException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.util.Arrays;
import java.util.Base64;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Cryptographic PIN &amp; Pattern hasher with constant-time equality checks.
 */
public class PinHasher {

    private static final Logger LOGGER = Logger.getLogger(PinHasher.class.getName());

    public static final int MIN_PATTERN_LENGTH = 4;
    public static final int MAX_PATTERN_LENGTH = 9;
    public static final int DEFAULT_ITERATIONS = 4_000;
    private static final int FAST_SHA256_ROUNDS = 64;

    private static final int SALT_LENGTH_BYTES = 16;
    private static final int KEY_LENGTH_BITS = 256;
    private static final String ALGORITHM = "PBKDF2WithHmacSHA256";

    public enum PatternValidationError {
        INVALID_NODES,
        DUPLICATE_NODES,
        TOO_SHORT_OR_LONG
    }

    public static final class HashedPattern {
        public final String hashBase64;
        public final String saltBase64;
        public final int iterations;
        public final int patternLength;

        public HashedPattern(String hashBase64, String saltBase64, int iterations, int patternLength) {
            this.hashBase64 = hashBase64;
            this.saltBase64 = saltBase64;
            this.iterations = iterations;
            this.patternLength = patternLength;
        }
    }

    private final int iterations;
    private final SecureRandom secureRandom;

    public PinHasher() {
        this(DEFAULT_ITERATIONS, new SecureRandom());
    }

    public PinHasher(int iterations, SecureRandom secureRandom) {
        this.iterations = iterations;
        this.secureRandom = secureRandom;
    }

    /**
     * Validates a 3x3 pattern sequence encoded with unique node characters '1'..'9'
     * of length {@link #MIN_PATTERN_LENGTH} to {@link #MAX_PATTERN_LENGTH}.
     */
    public PatternValidationError validatePattern(String pattern) {
        if (pattern == null) return PatternValidationError.TOO_SHORT_OR_LONG;
        boolean[] seen = new boolean[10];
        for (int i = 0; i < pattern.length(); i++) {
            char c = pattern.charAt(i);
            if (c < '1' || c > '9') {
                return PatternValidationError.INVALID_NODES;
            }
            int node = c - '0';
            if (seen[node]) {
                return PatternValidationError.DUPLICATE_NODES;
            }
            seen[node] = true;
        }
        if (pattern.length() < MIN_PATTERN_LENGTH || pattern.length() > MAX_PATTERN_LENGTH) {
            return PatternValidationError.TOO_SHORT_OR_LONG;
        }
        return null;
    }

    /**
     * Enforces pattern validation preconditions and throws {@link InvalidPatternException}
     * if the supplied pattern violates any rule.
     *
     * @param pattern candidate pattern sequence of unique digits '1'..'9'
     * @throws InvalidPatternException if pattern is null, wrong length, out of range, or has duplicates
     */
    public void requireValidPattern(String pattern) {
        PatternValidationError error = validatePattern(pattern);
        if (error != null) {
            LOGGER.log(Level.WARNING, "Rejected invalid pattern due to: {0}", error);
            throw new InvalidPatternException(error, "Invalid pattern: " + error.name());
        }
    }

    /**
     * Computes the collinear-expanded 3x3 swipe sequence for a tap pattern.
     * Example: tapping corners "1397" expands to "1236987" when swiped with straight lines,
     * ensuring joining the nodes in the correct pattern always matches reliably for Decoy Mode.
     */
    public static String expandCollinearPattern(String pattern) {
        if (pattern == null || pattern.length() < 2) {
            return pattern != null ? pattern : "";
        }
        StringBuilder sb = new StringBuilder(9);
        boolean[] visited = new boolean[10];

        int prev = pattern.charAt(0) - '0';
        if (prev < 1 || prev > 9) return pattern;
        sb.append((char) ('0' + prev));
        visited[prev] = true;

        for (int i = 1; i < pattern.length(); i++) {
            int curr = pattern.charAt(i) - '0';
            if (curr < 1 || curr > 9) return pattern;

            int r1 = (prev - 1) / 3;
            int c1 = (prev - 1) % 3;
            int r2 = (curr - 1) / 3;
            int c2 = (curr - 1) % 3;

            if (((r1 + r2) % 2 == 0) && ((c1 + c2) % 2 == 0)) {
                int midRow = (r1 + r2) / 2;
                int midCol = (c1 + c2) / 2;
                int midNode = midRow * 3 + midCol + 1;
                if (midNode >= 1 && midNode <= 9 && !visited[midNode]) {
                    sb.append((char) ('0' + midNode));
                    visited[midNode] = true;
                }
            }

            if (!visited[curr]) {
                sb.append((char) ('0' + curr));
                visited[curr] = true;
            }
            prev = curr;
        }
        return sb.toString();
    }

    /**
     * Derives a salted PBKDF2-HMAC-SHA256 hash for a validated pattern.
     *
     * <p><b>Precondition:</b> {@code pattern} must satisfy {@link #requireValidPattern(String)}.</p>
     * <p><b>Postcondition:</b> Returned {@link HashedPattern} has non-empty Base64 hash and salt
     * and positive iteration count.</p>
     * <p><b>Invariant:</b> {@code iterations > 0} and salt length equals {@value #SALT_LENGTH_BYTES} bytes.</p>
     */
    public HashedPattern hashPattern(String pattern) {
        // Precondition
        requireValidPattern(pattern);

        byte[] salt = new byte[SALT_LENGTH_BYTES];
        secureRandom.nextBytes(salt);
        byte[] derived = deriveKey(pattern.toCharArray(), salt, iterations);
        HashedPattern result = new HashedPattern(
                Base64.getEncoder().encodeToString(derived),
                Base64.getEncoder().encodeToString(salt),
                iterations,
                pattern.length()
        );

        // Postconditions and invariants
        assert result.hashBase64 != null && !result.hashBase64.isEmpty();
        assert result.saltBase64 != null && !result.saltBase64.isEmpty();
        assert result.iterations > 0;
        assert result.patternLength == pattern.length();
        LOGGER.log(Level.INFO, "Derived PBKDF2 pattern hash (length={0})", pattern.length());
        return result;
    }

    public boolean verifyPattern(String candidatePattern, HashedPattern stored) {
        if (candidatePattern == null || stored == null) return false;
        byte[] salt;
        byte[] expectedHash;
        try {
            salt = Base64.getDecoder().decode(stored.saltBase64);
            expectedHash = Base64.getDecoder().decode(stored.hashBase64);
        } catch (IllegalArgumentException e) {
            LOGGER.log(Level.WARNING, "Malformed Base64 stored pattern hash", e);
            return false;
        }
        byte[] actualHash = deriveKey(candidatePattern.toCharArray(), salt, stored.iterations);
        return constantTimeEquals(actualHash, expectedHash);
    }

    /**
     * Derives a fast salted SHA-256 verifier for zero-latency pattern checking.
     *
     * <p><b>Precondition:</b> {@code secret} must be non-null and non-empty.</p>
     * <p><b>Postcondition:</b> Returned hash and salt are non-empty Base64 strings.</p>
     */
    public HashedPattern hashFast(String secret) {
        // Precondition
        if (secret == null || secret.isEmpty()) {
            throw new InvalidPatternException(
                    PatternValidationError.TOO_SHORT_OR_LONG,
                    "Secret pattern cannot be null or empty"
            );
        }
        byte[] salt = new byte[SALT_LENGTH_BYTES];
        secureRandom.nextBytes(salt);
        byte[] digest = deriveFastSha256(secret, salt);
        HashedPattern result = new HashedPattern(
                Base64.getEncoder().encodeToString(digest),
                Base64.getEncoder().encodeToString(salt),
                FAST_SHA256_ROUNDS,
                secret.length()
        );

        // Postconditions
        assert result.hashBase64 != null && !result.hashBase64.isEmpty();
        assert result.saltBase64 != null && !result.saltBase64.isEmpty();
        assert result.iterations == FAST_SHA256_ROUNDS;
        return result;
    }

    public boolean verifyFast(String candidate, String expectedHashBase64, String saltBase64) {
        if (candidate == null || expectedHashBase64 == null || saltBase64 == null) {
            return false;
        }
        try {
            byte[] salt = Base64.getDecoder().decode(saltBase64);
            byte[] expected = Base64.getDecoder().decode(expectedHashBase64);
            byte[] actual = deriveFastSha256(candidate, salt);
            return constantTimeEquals(actual, expected);
        } catch (IllegalArgumentException e) {
            LOGGER.log(Level.WARNING, "Malformed Base64 fast pattern verifier", e);
            return false;
        }
    }

    private byte[] deriveFastSha256(String secret, byte[] salt) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] secretBytes = secret.getBytes(StandardCharsets.UTF_8);
            md.update(salt);
            byte[] state = md.digest(secretBytes);
            for (int i = 1; i < FAST_SHA256_ROUNDS; i++) {
                md.reset();
                md.update(salt);
                md.update(state);
                state = md.digest(secretBytes);
            }
            Arrays.fill(secretBytes, (byte) 0);
            return state;
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private byte[] deriveKey(char[] chars, byte[] salt, int iterCount) {
        PBEKeySpec spec = new PBEKeySpec(chars, salt, iterCount, KEY_LENGTH_BITS);
        try {
            SecretKeyFactory factory = SecretKeyFactory.getInstance(ALGORITHM);
            return factory.generateSecret(spec).getEncoded();
        } catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
            throw new IllegalStateException("PBKDF2WithHmacSHA256 unavailable", e);
        } finally {
            spec.clearPassword();
            Arrays.fill(chars, '\u0000');
        }
    }

    /**
     * Constant-time byte array comparison that always iterates over every byte when lengths match.
     */
    public static boolean constantTimeEquals(byte[] a, byte[] b) {
        if (a == null || b == null || a.length != b.length) {
            return false;
        }
        int diff = 0;
        for (int i = 0; i < a.length; i++) {
            diff |= (a[i] ^ b[i]);
        }
        return diff == 0;
    }
}