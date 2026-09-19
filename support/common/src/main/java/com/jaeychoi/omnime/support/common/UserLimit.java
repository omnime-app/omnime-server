package com.jaeychoi.omnime.support.common;

import java.util.UUID;

/**
 * 사람마다 다를 수 있는 상한 하나.
 *
 * <p><b>요금제가 정한다.</b> 무료와 구독자의 상한이 다르므로 고정값 하나로 들고 있을 수 없다. 누가 어느
 * 요금제인지는 이것을 쓰는 도메인이 알 필요가 없고 알아서도 안 된다 — {@link QuotaPeriods}와 같은
 * 까닭이다. 두 도메인을 함께 아는 {@code app:api}가 요금제에서 값을 꺼내 넘긴다.
 */
@FunctionalInterface
public interface UserLimit {

    int of(UUID userId);

    /** 모두에게 같은 값. 요금제가 없는 테스트와 조립 이전의 기본값이다. */
    static UserLimit fixed(int value) {
        return userId -> value;
    }
}
