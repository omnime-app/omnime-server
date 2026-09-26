package com.jaeychoi.omnime.domain.schedule.sharing.link;

/** 소유자가 보는 켜진 링크 — 토큰 원문이 함께 있어 주소를 다시 보낼 수 있다. */
public record IssuedShareLink(ShareLink link, String token) {}
