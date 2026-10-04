package com.jaeychoi.omnime.domain.schedule.team;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * 모임 일정의 기록 — 일정의 모임 칸, 응답 줄({@code team_schedule_requests}), 회차별 빠짐({@code schedule_member_skips}).
 *
 * <p>응답 줄은 일정 행의 {@code @Version}을 건드리지 않는다 — 누가 답했다고 고치는 중인 사람이 충돌하면 안 된다(멤버 줄과 같다).
 */
public interface TeamScheduleRecords {

    /** 모임 일정이 하나도 없는 것으로 답한다. 모임 일정을 쓰지 않는 시험과 조립에 쓴다. */
    TeamScheduleRecords NONE = new TeamScheduleRecords() {
        @Override
        public Optional<ScheduleTeam> teamOf(UUID scheduleId) {
            return Optional.empty();
        }

        @Override
        public Map<UUID, ScheduleTeam> teamsOf(Collection<UUID> scheduleIds) {
            return Map.of();
        }

        @Override
        public List<TeamScheduleRequest> requestsOf(UUID scheduleId, UUID userId) {
            return List.of();
        }

        @Override
        public void save(TeamScheduleRequest request) {
            throw new UnsupportedOperationException("team schedules are not wired");
        }

        @Override
        public Set<LocalDate> skipsOf(UUID scheduleId, UUID userId) {
            return Set.of();
        }

        @Override
        public void skip(UUID scheduleId, UUID userId, LocalDate occurrenceDate) {
            throw new UnsupportedOperationException("team schedules are not wired");
        }
    };

    /** 모임 일정이면 그 모임 쪽 사실. 모임 일정이 아니거나 일정이 없으면 비어 있다. */
    Optional<ScheduleTeam> teamOf(UUID scheduleId);

    /** 그중 모임 일정인 것만 결과에 있다. */
    Map<UUID, ScheduleTeam> teamsOf(Collection<UUID> scheduleIds);

    /** 이 사람의 이 일정 응답 줄 전부(갈래·상태 무관), 만든 차례. */
    List<TeamScheduleRequest> requestsOf(UUID scheduleId, UUID userId);

    /** 줄 하나를 적는다 — 같은 id가 있으면 그 줄의 상태·회차·답한 때를 바꾼다. */
    void save(TeamScheduleRequest request);

    /** 이 사람이 빠진 회차(원래 날짜). */
    Set<LocalDate> skipsOf(UUID scheduleId, UUID userId);

    /** 이 사람을 이 회차에서 뺀다. 이미 빠져 있으면 아무 일도 없다. */
    void skip(UUID scheduleId, UUID userId, LocalDate occurrenceDate);
}
