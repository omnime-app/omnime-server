package com.jaeychoi.omnime.domain.interpretation.proposal;

/**
 * 하위 작업 한 줄의 이름 바꾸기.
 *
 * @param from 바꿀 줄을 가리키는 말. 해석 직후에는 사용자가 한 말이고, 줄을 찾은 뒤에는 그 줄의 제목이다
 * @param to 새 제목
 */
public record StepRename(String from, String to) {}
