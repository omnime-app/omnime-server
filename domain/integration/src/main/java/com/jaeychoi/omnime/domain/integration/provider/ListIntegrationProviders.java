package com.jaeychoi.omnime.domain.integration.provider;

import java.util.List;

import lombok.RequiredArgsConstructor;

/**
 * 한 종류의 제공자만 돌려준다. 메신저와 캘린더는 앱에서 서로 다른 화면에 뜨므로 목록도 그 축으로
 * 나뉘어야 한다 — 한꺼번에 내려보내면 두 화면이 각자 걸러야 하고, 그 판단이 앱에 박히면 제공자를
 * 늘릴 때마다 앱을 다시 내야 한다.
 *
 * <p>종류를 고르는 것은 호출자다. "종류를 말하지 않으면 무엇을 주는가"는 도메인이 아니라 HTTP 계약의
 * 문제라 여기서 정하지 않는다.
 */
@RequiredArgsConstructor
public class ListIntegrationProviders {

    private final IntegrationProviderRepository providers;

    public List<IntegrationProvider> list(IntegrationProviderKind kind) {
        return providers.findAllByKind(kind);
    }
}
