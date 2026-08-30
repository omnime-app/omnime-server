package com.jaeychoi.omnime.domain.integration.connection;

/**
 * 이 인가가 설치된 대상. 사용자 계정 하나가 아니라 <b>그 계정이 고른 공간</b>에 인가가 걸리는 제공자가
 * 있고, 그때 무엇을 골랐는지는 토큰 엔드포인트가 함께 알려준다.
 *
 * <p>Discord가 그렇다. 봇은 서버(길드)마다 따로 들어가므로 같은 사람이 서버를 둘 붙이면 연동도 둘이어야
 * 한다. 계정만 보고 묶으면 두 번째 서버가 첫 번째를 덮어쓰고, 앱에는 어느 서버가 붙어 있는지 말해 줄
 * 것이 남지 않는다 — Slack에서 워크스페이스를 계정 식별자에 넣은 것과 같은 이유다.
 *
 * <p>설치 대상이라는 개념이 없는 제공자는 이 값을 주지 않는다(Webex는 계정이 곧 전부이고, Slack은
 * 워크스페이스를 계정 응답의 {@code team_id}로 이미 알려 준다). 그런 제공자에게는 비어 있고, 연동은
 * 지금처럼 {@link IntegrationAccountLookup}이 확인한 계정으로 특정된다.
 *
 * <p>{@code name}은 사용자가 목록에서 이 연동을 알아볼 이름이다. 설치 대상을 아는 제공자에게는 계정
 * 이름보다 이쪽이 맞다 — 붙어 있는 것은 사람이 아니라 그 공간이다.
 */
public record IntegrationInstallation(String id, String name) {

    /** 식별자가 없으면 연동을 특정할 수 없다. 그런 값으로 계정 식별자를 덮어쓰지 않는다. */
    public boolean isUsable() {
        return id != null && !id.isBlank();
    }
}
