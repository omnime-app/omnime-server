package com.jaeychoi.omnime.domain.integration.provider;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 카탈로그에는 있지만 이 자리에 쓸 수 있는 종류가 아니다. 캘린더 동기화에 메신저 키를 주는 것이 그
 * 예다 — 막지 않으면 조회가 언제나 비어 있어 "아직 안 맞춘 것"과 구분되지 않는다.
 *
 * <p>{@link IntegrationProviderNotFoundException}과 나누는 이유는 앱이 할 일이 다르기 때문이다.
 * 없는 키는 오타이거나 서버가 아직 그 제공자를 모르는 것이고, 종류가 어긋난 것은 키를 엉뚱한
 * 엔드포인트에 보낸 것이다.
 */
public class IntegrationProviderKindMismatchException extends DomainException {

    public IntegrationProviderKindMismatchException(String key, IntegrationProviderKind expected) {
        super("Integration provider is not of kind " + expected + ": " + key);
    }
}
