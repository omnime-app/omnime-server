package com.jaeychoi.omnime.domain.interpretation.ai;

/**
 * 해석 입력의 모달리티 — AI에 무엇을 넣는가. 새 모달리티는 해석 파이프라인 자체가 바뀌는 일이라 닫혀
 * 있다. 어디서 왔는가라는 축은 {@link InterpretationSource}가 열린 문자열로 따로 들고 있다.
 */
public enum InterpretationInputKind {
    TEXT,
    IMAGE
}
