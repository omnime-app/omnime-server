package com.jaeychoi.omnime.domain.admin.usage;

import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.LabelCount;

/**
 * 입력 출처 하나의 해석 잡 결과를 상태별로. 상태 목록을 닫지 않는다 — {@code HELD}처럼 새 상태가 생겨도
 * 서버 배포만으로 화면에 나타나야 한다. {@code users}는 상태를 가리지 않은 고유 사용자 수다.
 */
public record ImportSourceOutcome(String inputSource, long jobs, long users, List<LabelCount> statuses) {}
