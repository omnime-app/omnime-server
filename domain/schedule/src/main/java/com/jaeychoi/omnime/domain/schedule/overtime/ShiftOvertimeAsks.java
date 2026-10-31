package com.jaeychoi.omnime.domain.schedule.overtime;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * 근무 종료 알림의 상태({@code shift_overtime_asks}) — 근무 하나 × 사람 하나에 "물었다 / 답했다" 한 줄. <b>같은 알림을 두 번 보내지 않는
 * 첫 겹</b>이다. 줄이 있으면 다시 묻지 않는다. 발송 원장의 {@code NotificationKey}가 둘째 겹이다.
 */
public interface ShiftOvertimeAsks {

    ShiftOvertimeAsks NONE = new ShiftOvertimeAsks() {
        @Override
        public List<ShiftEnded> endedBetween(Instant since, Instant now, UUID after, int limit) {
            return List.of();
        }

        @Override
        public boolean claim(UUID scheduleId, UUID userId, Instant at) {
            return false;
        }

        @Override
        public void answer(UUID scheduleId, UUID userId, ShiftOvertimeAnswer answer, Instant at) {
            throw new UnsupportedOperationException("no overtime ask store");
        }
    };

    /**
     * 실제 끝이 {@code (since, now]}에 든 근무, 일정 id 차례로 {@code after} 다음부터 {@code limit}개. 실제 끝은 근무 끝에 근무가 끝나기 전에
     * 남긴 연장 예정(근무 종료 후 쪽)을 더한 시각이다. 다음은 빠진다.
     *
     * <ul>
     *   <li>지운 근무, 종일 일정, 숨긴 모임(삭제 대기·운영자가 숨김)의 근무.
     *   <li>근무가 끝난 뒤에 연장을 남긴 근무 — 이미 기록했다.
     *   <li>근무 끝 시각 이후에 만들거나 고친 근무 — 지난날로 옮겼거나 지난 근무를 나중에 적은 것이라 "방금 끝났다"가 아니다.
     *   <li>이미 묻거나 답한 근무.
     * </ul>
     *
     * @param after 앞 쪽의 마지막 일정 id. 처음이면 비어 있다
     */
    List<ShiftEnded> endedBetween(Instant since, Instant now, UUID after, int limit);

    /**
     * 이 근무 × 사람에게 물을 권리를 끊는다 — 줄을 넣은 쪽만 {@code true}다(여러 대가 겹쳐도 한 번). 넣는 순간에도 근무가 살아 있고 그 사람이
     * 주인이며 근무 뒤에 남긴 연장이 없을 때만 넣는다.
     */
    boolean claim(UUID scheduleId, UUID userId, Instant at);

    /** 답을 남긴다. 줄이 없으면 만든다(묻기 전에 답한 것 — 그 뒤로 묻지 않는다), 있으면 답을 덮는다. */
    void answer(UUID scheduleId, UUID userId, ShiftOvertimeAnswer answer, Instant at);
}
