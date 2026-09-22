package com.jaeychoi.omnime.infrastructure.persistence.crypto;

import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 열쇠 설정. <b>번호가 이름에 있다</b> — {@code OMNIME_DATA_KEY_V1}, {@code _V2} …
 *
 * @param currentVersion 지금 <b>잠글 때</b> 쓸 번호. 읽기는 {@link #keys}에 있는 것 아무거나로 한다
 * @param keys 번호 → Base64 열쇠. 값이 비어 있는 항목은 <b>없는 것으로 본다</b> — 설정 틀에
 *     {@code _V2}를 미리 적어 두고 값을 나중에 넣는 것이 회전 절차의 첫 걸음이다
 */
@ConfigurationProperties(prefix = "data.encryption")
public record DataEncryptionProperties(int currentVersion, Map<Integer, String> keys) {}
