package com.example;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.example.data.security.PinHasher;
import com.example.domain.exception.InvalidPatternException;
import org.junit.Test;

/**
 * Unit tests for {@link PinHasher} covering equivalence partitions, boundary lengths (3, 4, 9, 10),
 * collinear drag expansion, PBKDF2 &amp; fast SHA-256 verification, and {@link InvalidPatternException}.
 */
public class PinHasherTest {

    @Test
    public void validatePattern_validAndInvalidPartitions_returnsExpectedErrors() {
        PinHasher hasher = new PinHasher();

        // Valid boundaries: length 4 and length 9
        assertNull(hasher.validatePattern("1234"));
        assertNull(hasher.validatePattern("123456789"));

        // Invalid length boundaries: null, 3, 10
        assertEquals(PinHasher.PatternValidationError.TOO_SHORT_OR_LONG, hasher.validatePattern(null));
        assertEquals(PinHasher.PatternValidationError.TOO_SHORT_OR_LONG, hasher.validatePattern("123"));
        assertEquals(PinHasher.PatternValidationError.DUPLICATE_NODES, hasher.validatePattern("1234567891"));

        // Invalid node ranges & duplicates
        assertEquals(PinHasher.PatternValidationError.INVALID_NODES, hasher.validatePattern("0123"));
        assertEquals(PinHasher.PatternValidationError.INVALID_NODES, hasher.validatePattern("12a4"));
        assertEquals(PinHasher.PatternValidationError.DUPLICATE_NODES, hasher.validatePattern("1224"));
    }

    @Test
    public void requireValidPattern_invalidPattern_throwsInvalidPatternException() {
        PinHasher hasher = new PinHasher();

        InvalidPatternException shortEx = assertThrows(
                InvalidPatternException.class,
                () -> hasher.requireValidPattern("12")
        );
        assertEquals(PinHasher.PatternValidationError.TOO_SHORT_OR_LONG, shortEx.getReason());

        InvalidPatternException dupEx = assertThrows(
                InvalidPatternException.class,
                () -> hasher.requireValidPattern("1231")
        );
        assertEquals(PinHasher.PatternValidationError.DUPLICATE_NODES, dupEx.getReason());

        InvalidPatternException badNodeEx = assertThrows(
                InvalidPatternException.class,
                () -> hasher.requireValidPattern("1049")
        );
        assertEquals(PinHasher.PatternValidationError.INVALID_NODES, badNodeEx.getReason());
    }

    @Test
    public void hashPattern_validPattern_verifiesWithUniqueSaltAndRejectsWrong() {
        PinHasher hasher = new PinHasher();
        PinHasher.HashedPattern first = hasher.hashPattern("1478");
        PinHasher.HashedPattern second = hasher.hashPattern("1478");

        assertNotEquals(first.saltBase64, second.saltBase64);
        assertNotEquals(first.hashBase64, second.hashBase64);
        assertTrue(hasher.verifyPattern("1478", first));
        assertFalse(hasher.verifyPattern("1479", first));
        assertFalse(hasher.verifyPattern(null, first));
        assertFalse(hasher.verifyPattern("1478", null));

        PinHasher.HashedPattern malformed = new PinHasher.HashedPattern("!!!", "!!!", 10, 4);
        assertFalse(hasher.verifyPattern("1478", malformed));
    }

    @Test
    public void hashFast_validAndInvalidInputs_verifiesAccurately() {
        PinHasher hasher = new PinHasher();
        PinHasher.HashedPattern fast = hasher.hashFast("1397");

        assertTrue(hasher.verifyFast("1397", fast.hashBase64, fast.saltBase64));
        assertFalse(hasher.verifyFast("1398", fast.hashBase64, fast.saltBase64));
        assertFalse(hasher.verifyFast(null, fast.hashBase64, fast.saltBase64));
        assertFalse(hasher.verifyFast("1397", null, fast.saltBase64));
        assertFalse(hasher.verifyFast("1397", "bad!!!", "bad!!!"));

        assertThrows(InvalidPatternException.class, () -> hasher.hashFast(""));
        assertThrows(InvalidPatternException.class, () -> hasher.hashFast(null));
    }

    @Test
    public void expandCollinearPattern_cornerAndEdgeInputs_insertsMidpointNodes() {
        assertEquals("1236987", PinHasher.expandCollinearPattern("1397"));
        assertEquals("159", PinHasher.expandCollinearPattern("19"));
        assertEquals("", PinHasher.expandCollinearPattern(null));
        assertEquals("1", PinHasher.expandCollinearPattern("1"));
        assertEquals("05", PinHasher.expandCollinearPattern("05"));
    }

    @Test
    public void constantTimeEquals_edgeCases_handlesNullAndLengthMismatch() {
        assertTrue(PinHasher.constantTimeEquals(new byte[] {1, 2, 3}, new byte[] {1, 2, 3}));
        assertFalse(PinHasher.constantTimeEquals(new byte[] {1, 2, 3}, new byte[] {1, 2, 4}));
        assertFalse(PinHasher.constantTimeEquals(new byte[] {1, 2}, new byte[] {1, 2, 3}));
        assertFalse(PinHasher.constantTimeEquals(null, new byte[] {1}));
        assertFalse(PinHasher.constantTimeEquals(new byte[] {1}, null));
    }
}
