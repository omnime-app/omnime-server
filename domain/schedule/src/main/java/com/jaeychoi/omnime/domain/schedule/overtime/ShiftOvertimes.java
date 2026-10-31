package com.jaeychoi.omnime.domain.schedule.overtime;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.ShiftOvertime;

/**
 * 근무의 연장 기록({@code shift_overtimes}) — 근무 일정 하나 × 사람 하나에 연장 하나. 개인 근무와 모임 근무가 같은 표를 쓴다. 일정 줄의 칸이
 * 아닌 까닭: 게시된 모임 근무는 근무표만 고치는 줄이고, 연장은 남긴 사람만 보는 개인 기록이다.
 *
 * <p>누가 남길 수 있나는 {@link RecordShiftOvertime}이 막는다. 이 창구는 막지 않는다 — 다만 읽기는 <b>남긴 사람 = 일정 주인 = 보는
 * 사람</b>인 줄만 돌려준다. 일정 주인이 바뀌면(모임 일정 넘기기) 옛 주인의 줄은 아무에게도 실리지 않는다.
 */
public interface ShiftOvertimes {

    /** 연장을 모르는 조립과 시험. */
    ShiftOvertimes NONE = new ShiftOvertimes() {
        @Override
        public Map<UUID, ShiftOvertime> mineOf(UUID userId, Collection<UUID> scheduleIds) {
            return Map.of();
        }

        @Override
        public Optional<ShiftOvertime> find(UUID scheduleId, UUID userId) {
            return Optional.empty();
        }

        @Override
        public Optional<Instant> recordedAt(UUID scheduleId, UUID userId) {
            return Optional.empty();
        }

        @Override
        public void put(UUID scheduleId, UUID userId, ShiftOvertime overtime, Instant at) {
            throw new UnsupportedOperationException("no overtime store");
        }

        @Override
        public boolean remove(UUID scheduleId, UUID userId) {
            return false;
        }

        @Override
        public List<RemovedShiftOvertime> removeAll(UUID scheduleId) {
            return List.of();
        }
    };

    /**
     * 보는 사람 자신의 연장, 일정마다. 그 사람이 지금 주인인 살아 있는 일정의 줄만 든다 — 남이 남긴 줄은 결과에 없다.
     *
     * @param scheduleIds 응답에 실을 일정들. 비어 있으면 조회하지 않는다
     */
    Map<UUID, ShiftOvertime> mineOf(UUID userId, Collection<UUID> scheduleIds);

    /** 그 사람이 그 일정에 남긴 연장. {@link #mineOf}와 같은 범위다. */
    Optional<ShiftOvertime> find(UUID scheduleId, UUID userId);

    /**
     * 그 연장을 마지막으로 남기거나 고친 때. {@link #find}와 같은 범위다. 근무가 끝나기 전에 남긴 것이 "연장 예정"이다 — Omni가 "연장 예정
     * 2시간 → 2시간 15분으로 변경할까요?"를 묻는 재료.
     */
    Optional<Instant> recordedAt(UUID scheduleId, UUID userId);

    /** 남기거나 고친다(한 사람 한 근무에 하나 — 있으면 덮는다). */
    void put(UUID scheduleId, UUID userId, ShiftOvertime overtime, Instant at);

    /** @return 지웠나 — 없었으면 거짓 */
    boolean remove(UUID scheduleId, UUID userId);

    /**
     * 그 근무의 연장 줄을 남긴 사람과 상관없이 모두 지운다 — 근무표가 근무를 지울 때({@link DropShiftOvertimes}). 읽기 범위(살아 있는 일정의
     * 주인)를 보지 않는다 — 막 지움 표시한 일정의 줄도 지운다.
     *
     * @return 지운 줄(남긴 사람·길이)
     */
    List<RemovedShiftOvertime> removeAll(UUID scheduleId);
}
