package com.jaeychoi.omnime.domain.integration;

import java.net.URI;

/**
 * 연동할 수 있는 외부 서비스 하나. 서버가 목록을 소유하므로 새 서비스를 붙일 때 앱을 새로 내보내지
 * 않아도 된다.
 *
 * <p>{@code available}이 거짓이면 목록에는 보이되 아직 연결할 수 없다. 클라이언트는 모르는 키를
 * "준비 중"으로 그리므로 행을 더하는 것만으로 안전하다.
 *
 * <p>{@code consentNotice}는 연동을 시작하기 전에 사용자에게 미리 알릴 말이다. 없으면 알릴 것이 없다는
 * 뜻이다. 문구를 앱에 두지 않는 이유는 목록을 서버가 갖는 이유와 같다 — 제공자가 정책을 바꾸거나
 * 표현을 다듬을 때 앱을 새로 배포하게 만들지 않는다.
 *
 * <p>{@code supportsMultiple}은 한 사용자가 이 제공자의 계정을 여럿 붙일 수 있는지다. Slack 토큰은
 * 워크스페이스 하나에만 통해서 여러 워크스페이스를 쓰는 사용자는 여러 번 연동해야 한다. 이 판단을
 * 앱에 하드코딩하면 제공자가 늘 때마다 앱을 다시 내야 하므로 카탈로그가 들고 있는다.
 */
public record IntegrationProvider(
        String key,
        String displayName,
        URI logoUrl,
        boolean available,
        boolean supportsMultiple,
        String consentNotice,
        int sortOrder) {}
