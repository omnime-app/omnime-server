package com.jaeychoi.omnime.domain.interpretation.earlier;

/**
 * 앞 턴의 줄 하나 — 번호 표의 한 줄과 모델에게 보일 글({@code 치과 · 2026-09-29 all day · pending}).
 *
 * @param text 번호 뒤에 붙는 글. 지금 모습(사용자 시간대)이다
 */
public record EarlierEntry(EarlierItem item, String text) {}
