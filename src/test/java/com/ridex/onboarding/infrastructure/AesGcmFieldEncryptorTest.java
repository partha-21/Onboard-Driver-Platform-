package com.ridex.onboarding.infrastructure;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class AesGcmFieldEncryptorTest {
    private static byte[] key(int fill) {
        byte[] k = new byte[32];
        java.util.Arrays.fill(k, (byte) fill);
        return k;
    }

    @Test
    void roundTripsAndNeverStoresPlaintext() {
        AesGcmFieldEncryptor enc = new AesGcmFieldEncryptor(key(7));
        String stored = enc.encrypt("TN0720110012345");
        assertFalse(stored.contains("TN0720110012345"));
        assertEquals("TN0720110012345", enc.decrypt(stored));
    }

    @Test
    void usesAFreshIvSoEqualValuesEncryptDifferently() {
        AesGcmFieldEncryptor enc = new AesGcmFieldEncryptor(key(7));
        assertFalse(enc.encrypt("same").equals(enc.encrypt("same")));
    }

    @Test
    void nullPassesThrough() {
        AesGcmFieldEncryptor enc = new AesGcmFieldEncryptor(key(7));
        assertNull(enc.encrypt(null));
        assertNull(enc.decrypt(null));
    }

    @Test
    void wrongKeyOrTamperedDataIsRejected() {
        String stored = new AesGcmFieldEncryptor(key(7)).encrypt("secret");
        assertThrows(IllegalStateException.class, () -> new AesGcmFieldEncryptor(key(8)).decrypt(stored));

        byte[] raw = Base64.getDecoder().decode(stored);
        raw[raw.length - 1] ^= 1;
        String tampered = Base64.getEncoder().encodeToString(raw);
        assertThrows(IllegalStateException.class, () -> new AesGcmFieldEncryptor(key(7)).decrypt(tampered));
    }

    @Test
    void keyMustBeValidAndPresent() {
        assertThrows(IllegalArgumentException.class, () -> new AesGcmFieldEncryptor(new byte[5]));
        assertThrows(IllegalArgumentException.class, () -> AesGcmFieldEncryptor.fromBase64(" "));
        assertThrows(IllegalArgumentException.class, () -> AesGcmFieldEncryptor.fromBase64(null));
        assertNotNull(AesGcmFieldEncryptor.fromBase64(Base64.getEncoder().encodeToString(key(1))));
    }
}
