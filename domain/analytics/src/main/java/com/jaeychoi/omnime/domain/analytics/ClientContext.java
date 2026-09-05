package com.jaeychoi.omnime.domain.analytics;

/**
 * 이벤트를 보낸 기기가 무엇인가.
 *
 * <p>네 값을 이벤트 본체에서 떼어 둔 이유는 성격이 다르기 때문이다. 이벤트는 "무엇을 눌렀나"이고
 * 이것은 "누른 자리가 어떤 환경인가"다 — 같은 버튼의 이탈률이 OS 버전이나 앱 버전에 따라 갈리는지가
 * 이 네 값으로만 읽힌다.
 *
 * <p>{@code appVersion}만 없을 수 있다. 클라이언트가 번들에서 읽는 값이라 읽지 못하는 경우가 있고,
 * 그때 이벤트 자체를 버리는 것보다 버전 없이 세는 편이 낫다.
 */
public record ClientContext(String appVersion, String osVersion, String locale, String timezone) {}
