package com.jaeychoi.omnime.domain.integration.connection;

/**
 * 저장소에 그대로 두면 안 되는 값의 암호문. {@code iv}는 암호문마다 새로 만들어지고 함께 저장된다 —
 * 같은 IV를 두 번 쓰면 AES-GCM의 보증이 무너진다.
 */
public record EncryptedSecret(byte[] iv, byte[] ciphertext) {}
