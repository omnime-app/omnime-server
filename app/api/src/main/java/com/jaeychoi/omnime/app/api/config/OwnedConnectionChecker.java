package com.jaeychoi.omnime.app.api.config;

import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionNotFoundException;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;

import lombok.RequiredArgsConstructor;

/**
 * 자동화 재정의가 가리키는 연동이 <b>이 사용자의 것인지</b> 본다.
 *
 * <p>검증이 여기 있는 이유는 {@code domain:user}가 연동 카탈로그를 알지 못하기 때문이다 — 자동화
 * 설정은 연동 id를 불투명한 UUID로만 들고, 그것이 실재하는지 누구 것인지는 두 도메인을 함께 아는
 * {@code app:api}가 본다. {@code KnownInputSourceKeys}가 출처 키에 대해 하는 일과 같다.
 *
 * <p><b>모르는 id를 조용히 저장하지 않는다.</b> 저장해 두면 사용자는 설정을 바꿨다고 믿는데 그 재정의는
 * 어느 입력에도 걸리지 않는다. 남의 연동 id를 실어 보내는 시도도 여기서 걸린다 —
 * {@code findByIdAndUserId}가 소유자까지 함께 본다.
 */
@RequiredArgsConstructor
public class OwnedConnectionChecker {

    private final IntegrationConnectionRepository connections;

    public void requireOwned(UUID userId, UUID connectionId) {
        connections
                .findByIdAndUserId(connectionId, userId)
                .orElseThrow(() -> new IntegrationConnectionNotFoundException(connectionId));
    }
}
