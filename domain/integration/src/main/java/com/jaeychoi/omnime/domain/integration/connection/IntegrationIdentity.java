package com.jaeychoi.omnime.domain.integration.connection;

/**
 * 연동한 외부 계정의 신원. 제공자의 "내 정보" API에서 얻는다.
 *
 * <p>{@code subject}는 제공자 안에서만 유일하다. 로그인 계정과 엮지 않는다 — 연동은 이 사용자가
 * 가진 부가 자원이지 다른 신원이 아니다.
 *
 * <p>{@code label}은 사용자가 연동 목록에서 이 계정을 알아볼 이름이다. 같은 제공자를 여러 번 연동할 수
 * 있으면(Slack 워크스페이스) 제공자 이름만으로는 무엇이 무엇인지 알 수 없다. 주지 않는 제공자도
 * 있으므로 비어 있을 수 있고, 그러면 앱이 제공자 이름만 보여준다.
 */
public record IntegrationIdentity(String subject, String email, String label) {

    /**
     * 인가가 계정이 아니라 그 계정이 고른 공간에 걸렸으면 연동을 그 공간으로 특정한다.
     *
     * <p>{@code subject}를 설치 대상 id로 바꾼다. 계정 id를 함께 엮지 않는 이유는 Discord에서 우리가
     * 읽는 것을 정하는 것이 봇의 길드 소속과 권한이지 동의한 사람이 아니기 때문이다 — 같은 서버를 다른
     * Discord 계정으로 다시 붙이면 그것은 새 연동이 아니라 같은 연동의 재동의다. 계정까지 넣으면 같은
     * 서버가 이름이 똑같은 두 줄로 늘고 같은 채널이 두 번 들어온다. Slack이 {@code team_id}에
     * {@code user_id}를 붙이는 것은 반대로 사용자 토큰이 볼 수 있는 대화가 사람마다 다르기 때문이다.
     *
     * <p>{@code email}은 그대로 둔다. 동의한 사람이 누구인지는 공간이 바뀌어도 그 사람의 사실이다.
     */
    public IntegrationIdentity installedInto(IntegrationInstallation installation) {
        if (installation == null || !installation.isUsable()) {
            return this;
        }
        return new IntegrationIdentity(installation.id(), email, installation.name());
    }
}
