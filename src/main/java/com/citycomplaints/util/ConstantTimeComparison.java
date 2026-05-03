package com.citycomplaints.util;

/**
 * Utility for constant-time string comparison.
 * Prevents timing attacks when comparing sensitive strings like secrets.
 */
public class ConstantTimeComparison {

    /**
     * Compare two strings in constant time to prevent timing attacks.
     * 
     * @param actual the actual value
     * @param expected the expected value
     * @return true if equal, false otherwise
     */
    public static boolean equals(String actual, String expected) {
        if (actual == null || expected == null) {
            return actual == expected;
        }

        byte[] actualBytes = actual.getBytes();
        byte[] expectedBytes = expected.getBytes();

        return equals(actualBytes, expectedBytes);
    }

    /**
     * Compare two byte arrays in constant time.
     * 
     * @param actual the actual value
     * @param expected the expected value
     * @return true if equal, false otherwise
     */
    public static boolean equals(byte[] actual, byte[] expected) {
        if (actual == null || expected == null) {
            return actual == expected;
        }

        int result = 0;
        int minLength = Math.min(actual.length, expected.length);

        // Compare up to minLength
        for (int i = 0; i < minLength; i++) {
            result |= actual[i] ^ expected[i];
        }

        // XOR length difference (if lengths differ)
        result |= actual.length ^ expected.length;

        return result == 0;
    }
}
