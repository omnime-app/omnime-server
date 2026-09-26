package com.jaeychoi.omnime.domain.schedule.sharing.link;

/**
 * 소유자가 보는 켜진 링크 — 토큰 원문이 함께 있어 주소를 다시 보낼 수 있다.
 *
 * @param joined 지금 함께하는 사람 중 이 링크로 들어온 수. 나가거나 빠진 사람은 세지 않는다 — 그 자리는 돌아온다
 */
public record IssuedShareLink(ShareLink link, String token, int joined) {

    /** 막 만든 링크 — 아직 아무도 들어오지 않았다. */
    public IssuedShareLink(ShareLink link, String token) {
        this(link, token, 0);
    }
}
