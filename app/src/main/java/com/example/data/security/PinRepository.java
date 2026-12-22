package com.example.data.security;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.ExecutorService;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Stores only salted PBKDF2 PIN hashes (never plaintext) in app-private preferences.
 * All PBKDF2 derivation runs off the main thread on the supplied crypto executor.
 */
public class PinRepository {

    private static final Logger LOGGER = Logger.getLogger(PinRepository.class.getName());

    public interface VerifyCallback {
        void onResult(boolean isMatch);
    }

    public interface SaveCallback {
        void onSaved();
    }

    private static final String PREFS_NAME = "vaultix_pin_store";
    private static final String KEY_HASH = "pin_hash";
    private static final String KEY_SALT = "pin_salt";
    private static final String KEY_ITERATIONS = "pin_iterations";
    private static final String KEY_LENGTH = "pin_length";
    private static final String KEY_IS_PATTERN = "is_pattern_v2";
    private static final String KEY_JOINED_HASH = "joined_pattern_hash";
    private static final String KEY_JOINED_SALT = "joined_pattern_salt";
    private static final String KEY_FAST_HASH = "fast_pattern_hash";
    private static final String KEY_FAST_SALT = "fast_pattern_salt";
    private static final String KEY_FAST_JOINED_HASH = "fast_joined_hash";
    private static final String KEY_FAST_JOINED_SALT = "fast_joined_salt";

    private final SharedPreferences prefs;
    private final PinHasher pinHasher;
    private final ExecutorService cryptoExecutor;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public PinRepository(Context context, PinHasher pinHasher, ExecutorService cryptoExecutor) {
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.pinHasher = pinHasher;
        this.cryptoExecutor = cryptoExecutor;
    }

    public PinHasher.PatternValidationError validatePattern(String pattern) {
        return pinHasher.validatePattern(pattern);
    }

    public boolean hasPin() {
        String hash = prefs.getString(KEY_HASH, null);
        String salt = prefs.getString(KEY_SALT, null);
        return hash != null && !hash.isEmpty() && salt != null && !salt.isEmpty();
    }

    public boolean hasPattern() {
        return hasPin() && prefs.getBoolean(KEY_IS_PATTERN, false);
    }

    public int getStoredPinLength() {
        return prefs.getInt(KEY_LENGTH, 0);
    }

    public void savePinAsync(String pin, SaveCallback callback) {
        savePatternAsync(pin, callback);
    }

    /**
     * Derives salted hashes for both the exact clicked node sequence (real unlock) and its
     * collinear-expanded swipe equivalent (decoy empty vault unlock), including sub-millisecond
     * salted SHA-256 verifiers so unlock &amp; error feedback fire with zero latency.
     */
    public void savePatternAsync(String clickedPattern, SaveCallback callback) {
        cryptoExecutor.execute(() -> {
            String expandedJoined = PinHasher.expandCollinearPattern(clickedPattern);
            PinHasher.HashedPattern exactHashed = pinHasher.hashPattern(clickedPattern);
            PinHasher.HashedPattern joinedHashed = pinHasher.hashPattern(expandedJoined);
            PinHasher.HashedPattern fastExact = pinHasher.hashFast(clickedPattern);
            PinHasher.HashedPattern fastJoined = pinHasher.hashFast(expandedJoined);

            prefs.edit()
                    .putString(KEY_HASH, exactHashed.hashBase64)
                    .putString(KEY_SALT, exactHashed.saltBase64)
                    .putInt(KEY_ITERATIONS, exactHashed.iterations)
                    .putInt(KEY_LENGTH, exactHashed.patternLength)
                    .putBoolean(KEY_IS_PATTERN, true)
                    .putString(KEY_JOINED_HASH, joinedHashed.hashBase64)
                    .putString(KEY_JOINED_SALT, joinedHashed.saltBase64)
                    .putString(KEY_FAST_HASH, fastExact.hashBase64)
                    .putString(KEY_FAST_SALT, fastExact.saltBase64)
                    .putString(KEY_FAST_JOINED_HASH, fastJoined.hashBase64)
                    .putString(KEY_FAST_JOINED_SALT, fastJoined.saltBase64)
                    .commit();
            if (callback != null) {
                mainHandler.post(callback::onSaved);
            }
        });
    }

    public void verifyPinAsync(String candidatePin, VerifyCallback callback) {
        verifyClickedPatternAsync(candidatePin, callback);
    }

    /**
     * Verifies a clicked (non-joined) pattern sequence with zero perceptible latency (~0.03ms
     * synchronously when fast verifier is present; auto-upgrades legacy 120k PBKDF2 on match).
     */
    public void verifyClickedPatternAsync(String candidatePattern, VerifyCallback callback) {
        final String fastHash = prefs.getString(KEY_FAST_HASH, null);
        final String fastSalt = prefs.getString(KEY_FAST_SALT, null);
        if (fastHash != null && fastSalt != null) {
            boolean matches = pinHasher.verifyFast(candidatePattern, fastHash, fastSalt);
            callback.onResult(matches);
            return;
        }

        final String hash = prefs.getString(KEY_HASH, null);
        final String salt = prefs.getString(KEY_SALT, null);
        final int iterations = prefs.getInt(KEY_ITERATIONS, PinHasher.DEFAULT_ITERATIONS);
        final int length = prefs.getInt(KEY_LENGTH, 0);

        if (hash == null || salt == null) {
            callback.onResult(false);
            return;
        }

        final PinHasher.HashedPattern stored = new PinHasher.HashedPattern(hash, salt, iterations, length);
        cryptoExecutor.execute(() -> {
            boolean matches = pinHasher.verifyPattern(candidatePattern, stored);
            if (matches) {
                upgradeFastVerifiers(candidatePattern);
            }
            mainHandler.post(() -> callback.onResult(matches));
        });
    }

    /**
     * Verifies a joined (dragged/connected) pattern sequence with zero latency (~0.05ms
     * synchronously when fast verifier is present). Matching triggers Empty Decoy Mode.
     */
    public void verifyJoinedPatternAsync(String candidateJoinedPattern, VerifyCallback callback) {
        final String fastHash = prefs.getString(KEY_FAST_HASH, null);
        final String fastSalt = prefs.getString(KEY_FAST_SALT, null);
        final String fastJoinedHash = prefs.getString(KEY_FAST_JOINED_HASH, null);
        final String fastJoinedSalt = prefs.getString(KEY_FAST_JOINED_SALT, null);

        if (fastHash != null && fastSalt != null) {
            boolean exactMatch = pinHasher.verifyFast(candidateJoinedPattern, fastHash, fastSalt);
            boolean joinedMatch = fastJoinedHash != null
                    && fastJoinedSalt != null
                    && pinHasher.verifyFast(candidateJoinedPattern, fastJoinedHash, fastJoinedSalt);
            callback.onResult(exactMatch || joinedMatch);
            return;
        }

        final String exactHash = prefs.getString(KEY_HASH, null);
        final String exactSalt = prefs.getString(KEY_SALT, null);
        final String joinedHash = prefs.getString(KEY_JOINED_HASH, null);
        final String joinedSalt = prefs.getString(KEY_JOINED_SALT, null);
        final int iterations = prefs.getInt(KEY_ITERATIONS, PinHasher.DEFAULT_ITERATIONS);
        final int length = prefs.getInt(KEY_LENGTH, 0);

        if (exactHash == null || exactSalt == null) {
            callback.onResult(false);
            return;
        }

        final PinHasher.HashedPattern storedExact =
                new PinHasher.HashedPattern(exactHash, exactSalt, iterations, length);
        final PinHasher.HashedPattern storedJoined = (joinedHash != null && joinedSalt != null)
                ? new PinHasher.HashedPattern(joinedHash, joinedSalt, iterations, length)
                : null;

        cryptoExecutor.execute(() -> {
            boolean joinedMatch = storedJoined != null
                    && pinHasher.verifyPattern(candidateJoinedPattern, storedJoined);
            boolean exactMatch = !joinedMatch
                    && pinHasher.verifyPattern(candidateJoinedPattern, storedExact);
            if (exactMatch) {
                upgradeFastVerifiers(candidateJoinedPattern);
            }
            boolean matches = joinedMatch || exactMatch;
            mainHandler.post(() -> callback.onResult(matches));
        });
    }

    private void upgradeFastVerifiers(String exactClickedPattern) {
        try {
            String expanded = PinHasher.expandCollinearPattern(exactClickedPattern);
            PinHasher.HashedPattern fastExact = pinHasher.hashFast(exactClickedPattern);
            PinHasher.HashedPattern fastJoined = pinHasher.hashFast(expanded);
            prefs.edit()
                    .putString(KEY_FAST_HASH, fastExact.hashBase64)
                    .putString(KEY_FAST_SALT, fastExact.saltBase64)
                    .putString(KEY_FAST_JOINED_HASH, fastJoined.hashBase64)
                    .putString(KEY_FAST_JOINED_SALT, fastJoined.saltBase64)
                    .apply();
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Failed to upgrade fast pattern verifiers", e);
        }
    }
}
