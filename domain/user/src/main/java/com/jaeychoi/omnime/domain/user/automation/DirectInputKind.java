package com.jaeychoi.omnime.domain.user.automation;

/**
 * 사용자가 앱에서 곧바로 넣는 입력의 모달리티. AI에 무엇을 넣는가라는 축이라 닫혀 있다 — 새 제공자를
 * 붙이는 것과 달리 새 모달리티는 해석 파이프라인 자체가 바뀌는 일이다.
 *
 * <p>어디서 왔는가라는 축은 {@link InputSourceKey}가 열린 문자열로 들고 있다.
 *
 * <p>음성은 여기 없다. 예전 {@code AUDIO}는 값만 있고 구현된 적이 없어 자동화 설정 화면에만 "음성"
 * 항목이 떠 있었다 — 설정은 있는데 기능이 없는 상태였다. V38에서 그 재정의 행도 함께 지웠다. 지금의
 * 음성은 기기가 받아쓴 글이라 모달리티가 아니라 문이고, {@link AppOriginKind#VOICE}에 있다.
 */
public enum DirectInputKind {
    TEXT,
    IMAGE
}
