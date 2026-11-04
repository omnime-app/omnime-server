package com.jaeychoi.omnime.domain.roster.publish;

import java.util.UUID;

/**
 * 게시된 근무표의 임시 멤버를 회원으로 전환했다(임시 멤버 서버 3) — 그 회원에게 한 번 알린다("‘카페팀’ 12월 근무표에 내 근무 9개가
 * 추가됐어요."). 열쇠는 {@code team:roster:{근무표}:converted:{근무 멤버}}다 — 근무 멤버 하나는 한 번만 전환된다.
 *
 * @param memberId 전환한 근무 멤버 번호(그대로다)
 * @param userId 전환받은 회원
 * @param addedShifts 캘린더에 더한 오늘 이후 근무 수 — 0이면 알리지 않는다
 */
public record RosterGuestConverted(
        UUID rosterId, UUID teamId, String title, UUID memberId, UUID userId, int addedShifts) {}
