package com.jaeychoi.omnime.domain.roster.check;

import java.time.LocalDate;

import com.jaeychoi.omnime.domain.roster.request.RequestKind;

/**
 * 들어주지 못한 신청 하나와 그날의 사정(화면 6절 "못 들어준 신청을 누르면 그날 왜 필요했는지"). 문장은 {@code app:api}가 이 숫자로 만든다 —
 * 다른 사람을 가리키지 않고 수만 말한다.
 *
 * @param shiftId 휴무 희망이면 그날 든 근무, 원해요면 원한 근무
 * @param positionId 휴무 희망이면 그날 든 포지션. 원해요나 포지션 없는 근무 규칙이면 비어 있다
 * @param sameRequests 그날 같은 신청(휴무 희망 / 같은 근무 원해요)을 낸 근무할 멤버 수 — 이 사람 포함
 * @param required 그날 그 칸(휴무 희망) / 그 근무 전체(원해요)의 필요 인원
 */
public record UnmetRequest(
        LocalDate date, RequestKind kind, String shiftId, String positionId, int sameRequests, int required) {}
