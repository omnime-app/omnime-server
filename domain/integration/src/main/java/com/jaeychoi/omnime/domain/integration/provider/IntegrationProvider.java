package com.jaeychoi.omnime.domain.integration.provider;

import java.net.URI;

/**
 * 연동할 수 있는 외부 서비스 하나. 서버가 목록을 소유하므로 새 서비스를 붙일 때 앱을 새로 내보내지
 * 않아도 된다.
 *
 * <p>{@code available}이 거짓이면 목록에는 보이되 아직 연결할 수 없다. 클라이언트는 모르는 키를
 * "준비 중"으로 그리므로 행을 더하는 것만으로 안전하다.
 *
 * <p>{@code consentNotice}는 제공자를 고른 뒤 동의 화면으로 넘어가기 전에 무슨 일이 일어나는지 설명하는
 * 말이다. 없으면 알릴 것이 없다는 뜻이다. 문구를 앱에 두지 않는 이유는 목록을 서버가 갖는 이유와
 * 같다 — 제공자가 정책을 바꾸거나 표현을 다듬을 때 앱을 새로 배포하게 만들지 않는다.
 *
 * <p>{@code requirementNotice}는 연동하려면 사용자가 미리 갖춰야 하는 것을 목록 행에 붙이는 한 줄이다.
 * {@code consentNotice}와 쓰이는 시점이 달라 따로 둔다 — 동의 안내는 제공자를 고른 뒤에 보여 주는
 * 설명이고, 이쪽은 고르기 전에 보여 주는 제약이다. 없으면 목록 단계에서 알릴 제약이 없다는 뜻이다.
 *
 * <p>{@code kind}는 이 제공자가 어떤 종류인지다. 메신저와 캘린더는 앱에서 서로 다른 화면에 뜨므로
 * 목록을 그 축으로 나눠 준다. 종류가 늘어도 행을 더하는 것으로 끝난다.
 *
 * <p>{@code supportsMultiple}은 한 사용자가 이 제공자의 계정을 여럿 붙일 수 있는지다. Slack 토큰은
 * 워크스페이스 하나에만 통해서 여러 워크스페이스를 쓰는 사용자는 여러 번 연동해야 한다. 이 판단을
 * 앱에 하드코딩하면 제공자가 늘 때마다 앱을 다시 내야 하므로 카탈로그가 들고 있는다.
 */
public record IntegrationProvider(
        String key,
        IntegrationProviderKind kind,
        String displayName,
        URI logoUrl,
        boolean available,
        String consentNotice,
        String requirementNotice,
        int sortOrder) {

    /**
     * 이 자리가 요구하는 종류인지 확인한다. 종류로 갈라지는 엔드포인트가 늘어도 판정은 카탈로그 행이
     * 하고, 호출자는 무엇을 기대하는지만 말한다.
     */
    public IntegrationProvider requireKind(IntegrationProviderKind expected) {
        if (kind != expected) {
            throw new IntegrationProviderKindMismatchException(key, expected);
        }
        return this;
    }
}
