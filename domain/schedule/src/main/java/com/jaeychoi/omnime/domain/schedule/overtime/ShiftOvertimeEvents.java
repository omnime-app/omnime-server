package com.jaeychoi.omnime.domain.schedule.overtime;

/** 연장 쪽에서 사람에게 알릴 일. 푸시는 {@code domain:notification}의 것이라 {@code app:api}가 채운다. */
public interface ShiftOvertimeEvents {

    ShiftOvertimeEvents NONE = new ShiftOvertimeEvents() {
        @Override
        public void asked(ShiftOvertimeAsk ask) {}

        @Override
        public void dropped(DroppedShiftOvertime dropped) {}
    };

    /** 근무 종료 알림 한 통을 지금 보낸다. 부르는 쪽이 이 근무 × 사람의 묻기 권리를 이미 끊었다({@link ShiftOvertimeAsks#claim}). */
    void asked(ShiftOvertimeAsk ask);

    /** 근무표가 근무를 지워 연장을 함께 지웠다. 근무표를 잠근 트랜잭션 안에서 불린다 — 알림은 커밋된 뒤에만 보낸다. */
    void dropped(DroppedShiftOvertime dropped);
}
