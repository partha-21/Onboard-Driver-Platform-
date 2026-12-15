package com.ridex.onboarding.infrastructure;

/** Encrypts individual PII columns before they reach the database. */
public interface FieldEncryptor {
    String encrypt(String plain);

    String decrypt(String stored);
}
