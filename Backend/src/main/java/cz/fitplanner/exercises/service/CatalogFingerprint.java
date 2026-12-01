package cz.fitplanner.exercises.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Short fingerprint of everything the stored catalog is built from (names, descriptions, labels).
 * Stored on each exercise; when it differs from the current one the catalog is downloaded again.
 */
final class CatalogFingerprint {

    private static final int HEX_BYTES = 8;

    private CatalogFingerprint() {
    }

    static String of(String... parts) {
        MessageDigest sha = sha256();
        for (String part : parts) {
            sha.update(part.getBytes(StandardCharsets.UTF_8));
            sha.update((byte) 0);
        }
        return HexFormat.of().formatHex(sha.digest(), 0, HEX_BYTES);
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
