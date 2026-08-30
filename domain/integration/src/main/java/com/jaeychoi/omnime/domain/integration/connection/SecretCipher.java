package com.jaeychoi.omnime.domain.integration.connection;

/**
 * 액세스·리프레시 토큰을 저장 전에 암호화하는 포트.
 *
 * <p>연동 토큰은 사용자의 메신저 계정을 그대로 대신할 수 있는 값이다. DB 덤프 하나로 그 권한이 통째로
 * 새지 않도록 애플리케이션에서 암호화해 넣는다. 키 관리와 알고리즘은 인프라가 소유한다.
 */
public interface SecretCipher {

    EncryptedSecret encrypt(String plaintext);

    String decrypt(EncryptedSecret secret);
}
