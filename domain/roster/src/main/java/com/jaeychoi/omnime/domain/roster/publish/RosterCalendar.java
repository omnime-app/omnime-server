package com.jaeychoi.omnime.domain.roster.publish;

import java.util.Optional;
import java.util.UUID;

/**
 * 근무표가 멤버 캘린더에 닿는 창구 — 배정 한 칸 = 그 멤버 한 사람만의 모임 일정 하나(설계 4절 A). {@code domain:roster}는 일정 모듈을
 * 모르므로 {@code app:api}가 모임 일정의 길(만들기·지움 표시)로 채운다. 근무표를 잠근 트랜잭션 안에서 부른다.
 */
public interface RosterCalendar {

    /** 근무를 모르는 조립과 시험. */
    RosterCalendar NONE = new RosterCalendar() {
        @Override
        public Optional<UUID> create(ShiftEntry entry) {
            return Optional.empty();
        }

        @Override
        public boolean update(UUID scheduleId, ShiftEntry entry, boolean withReminders) {
            return false;
        }

        @Override
        public boolean isAlive(UUID scheduleId) {
            return false;
        }

        @Override
        public boolean remove(UUID scheduleId, UUID by) {
            return false;
        }

        @Override
        public int removeAll(UUID rosterId, UUID by) {
            return 0;
        }
    };

    /** 근무 일정을 만든다. @return 만든 일정. 그 사람이 더는 모임 멤버가 아니면 만들지 않고 비어 있다 */
    Optional<UUID> create(ShiftEntry entry);

    /**
     * 이어진 근무 일정의 내용(이름·시각·장소·메모)을 근무표 값으로 맞춘다.
     *
     * @param withReminders 미리 알림도 근무표 값으로 덮는다 — 근무표의 미리 알림이 바뀌었을 때만(멤버가 자기 근무에서 바꾼 알림을 지킨다)
     * @return 맞췄나 — 일정이 없거나 지워졌으면 거짓(부르는 쪽이 새로 만든다)
     */
    boolean update(UUID scheduleId, ShiftEntry entry, boolean withReminders);

    /** 이어진 근무 일정이 아직 살아 있나(지움 표시 전). */
    boolean isAlive(UUID scheduleId);

    /** 근무 일정을 지움 표시한다(근무표가 지웠다). @return 이번에 지웠나 — 이미 없으면 거짓 */
    boolean remove(UUID scheduleId, UUID by);

    /** 이 근무표의 근무 일정 전부를 지움 표시한다. @return 지운 수 */
    int removeAll(UUID rosterId, UUID by);
}
