package com.jaeychoi.omnime.domain.user;

/**
 * 사용자가 앱에서 곧바로 넣는 입력의 모달리티. AI에 무엇을 넣는가라는 축이라 닫혀 있다 — 새 제공자를
 * 붙이는 것과 달리 새 모달리티는 해석 파이프라인 자체가 바뀌는 일이다.
 *
 * <p>어디서 왔는가라는 축은 {@link InputSourceKey}가 열린 문자열로 들고 있다.
 */
public enum DirectInputKind {
    TEXT,
    IMAGE,
    AUDIO
}
