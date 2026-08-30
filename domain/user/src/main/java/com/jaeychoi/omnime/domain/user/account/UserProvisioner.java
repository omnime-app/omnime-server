package com.jaeychoi.omnime.domain.user.account;

import java.util.UUID;

/**
 * 새 사용자가 만들어진 직후 호출된다. 가입 시 다른 도메인이 해야 할 초기화(기본 카테고리 시드 등)를
 * 여기로 밀어낸다 — {@code domain:user}는 그 도메인을 직접 알지 못한다. 엮는 일은 {@code app:api}가
 * 한다.
 */
public interface UserProvisioner {

    void provision(UUID userId);
}
