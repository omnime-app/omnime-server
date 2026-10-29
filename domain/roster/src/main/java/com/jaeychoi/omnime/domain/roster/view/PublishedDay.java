package com.jaeychoi.omnime.domain.roster.view;

/**
 * 게시된 근무표의 하루를 보는 자리. 이름을 누구에게 보이는지는 {@code app:api}가 정한다 — 모임장은 차단 관계여도 이름을 본다(근무를 짜야
 * 한다, 2026-10-30), 근무할 멤버에게는 차단 관계인 사람의 이름이 빠진다.
 *
 * @param today 그날 근무. 기간 밖이면 비어 있을 수 있다
 * @param owner 보는 사람이 모임장이다
 */
public record PublishedDay(TodayShifts today, boolean owner) {}
