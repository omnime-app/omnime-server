package com.jaeychoi.omnime.domain.interpretation.proposal;

/**
 * 하위 작업 한 줄의 제목과 해낸 여부. 고치기 전 목록을 남기고, 고친 뒤 목록을 세우는 데 쓴다.
 *
 * <p>줄의 id를 들지 않는 이유는 <b>id가 저장할 때마다 새로 나기 때문이다.</b> 제안이 기다리는 동안
 * 사용자가 목록을 한 번만 고쳐도 모든 id가 바뀐다 — 그래서 줄은 제목으로 가리킨다.
 */
public record StepLine(String title, boolean done) {}
