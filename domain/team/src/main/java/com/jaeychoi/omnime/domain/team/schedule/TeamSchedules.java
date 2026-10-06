package com.jaeychoi.omnime.domain.team.schedule;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * 모임 일정 쪽에 묻고 시키는 창구. 모임 일정은 {@code domain:schedule}의 것이라 이 모듈이 직접 볼 수 없다 — 일정 쪽 유스케이스로
 * 채운 구현을 {@code app:api}가 꽂는다. 그전까지는 {@link #NONE}을 꽂는다.
 *
 * <p>바꾸는 창구({@link #detach}·{@link #hide}·{@link #unhide}·{@link #purge})는 모임을 잠근 트랜잭션 안에서 부른다 — 멤버 줄을
 * 지우는 일과 일정 정리가 함께 커밋되거나 함께 되돌아가야 한다.
 */
public interface TeamSchedules {

    /** {@link #latestUpcomingEndOf}의 "끝없음" — 반복 끝이 없는 앞으로 일정이 있다. 어떤 끝나는 날도 이보다 앞이다. */
    Instant ENDLESS = Instant.MAX;

    /** 일정이 하나도 없는 것으로 답하고 아무것도 하지 않는다. 모임 일정이 들어오기 전까지 쓴다. */
    TeamSchedules NONE = new TeamSchedules() {
        @Override
        public List<UpcomingTeamSchedule> upcomingOf(UUID teamId) {
            return List.of();
        }

        @Override
        public Optional<Instant> latestUpcomingEndOf(UUID teamId) {
            return Optional.empty();
        }

        @Override
        public List<ScheduleHandover> handoverNeededBy(UUID teamId, UUID userId) {
            return List.of();
        }

        @Override
        public LeaveOutlook leaveOutlookOf(UUID teamId, UUID userId) {
            return LeaveOutlook.none();
        }

        @Override
        public Map<UUID, TeamScheduleGlance> summariesFor(UUID userId, Set<UUID> teamIds) {
            return Map.of();
        }

        @Override
        public Map<UUID, Integer> openUpcomingCountsOf(Set<UUID> teamIds) {
            return Map.of();
        }

        @Override
        public void detach(UUID teamId, UUID userId, ScheduleManagers managers) {}

        @Override
        public void hide(UUID teamId) {}

        @Override
        public void unhide(UUID teamId) {}

        @Override
        public void purge(UUID teamId) {}

        @Override
        public void memberJoined(UUID teamId, UUID userId) {}

        @Override
        public void archived(UUID teamId) {}
    };

    /** 앞으로 일정. 있으면 모임을 삭제할 수 없다. */
    List<UpcomingTeamSchedule> upcomingOf(UUID teamId);

    /**
     * 앞으로 일정 중 가장 늦게 끝나는 때. 끝나는 날을 이보다 앞당길 수 없다. 끝없는 반복이 있으면 {@link #ENDLESS}, 앞으로 일정이
     * 없으면 비어 있다.
     */
    Optional<Instant> latestUpcomingEndOf(UUID teamId);

    /**
     * 이 사람이 만든 앞으로 일정 중 나가기 전에 관리자를 골라야 하는 것과 그 후보. 참여자가 없는 앞으로 일정은 고를 것이 없어 빠진다 —
     * 나가면 지워진다.
     */
    List<ScheduleHandover> handoverNeededBy(UUID teamId, UUID userId);

    /**
     * 이 사람이 지금 모임을 나가면 일정에 무슨 일이 생기나 — 나가기 전 화면(D7·D7c)이 보여 준다. 바꾸지 않는다. 나가기의 409
     * ({@link #handoverNeededBy})가 안전망으로 남는다.
     */
    LeaveOutlook leaveOutlookOf(UUID teamId, UUID userId);

    /**
     * 모임마다 이 사람이 보는 일정 요약 — 내 캘린더의 다음 일정과 내가 관리하는 일정에 기다리는 참여 신청 수. 모임 수와 상관없이 한 번에
     * 센다. 다음 일정도 기다리는 신청도 없는 모임은 결과에 없을 수 있다({@link TeamScheduleGlance#none()}로 읽는다).
     */
    Map<UUID, TeamScheduleGlance> summariesFor(UUID userId, Set<UUID> teamIds);

    /**
     * 모임마다 멤버 모두에게 보낸 앞으로 일정의 수 — 아직 멤버가 아닌 사람(가입 신청 중·초대 미리보기)에게 수만 알린다. 고른 멤버에게만
     * 보낸 일정과 숨긴 일정은 세지 않는다. 모임 수와 상관없이 한 번에 세고, 하나도 없는 모임은 결과에 없을 수 있다(0으로 읽는다).
     */
    Map<UUID, Integer> openUpcomingCountsOf(Set<UUID> teamIds);

    /**
     * 이 사람을 모임 일정에서 떼어 낸다 — 만든 일정은 관리자에게 넘기고, 참여자 없는 앞으로 일정은 지우고, 이 모임 일정의 이
     * 사람 멤버 줄을 모두 지운다. 일정 조율(시간 투표)에서도 빠진다 — 그 사람이 만든 것은 그만둔다.
     */
    void detach(UUID teamId, UUID userId, ScheduleManagers managers);

    /**
     * 삭제 대기 동안 모임 일정을 캘린더에서 뺀다(행은 지우지 않는다 — 되살릴 수 있게). 끝나지 않은 일정 조율(시간 투표)은 그만둔다 —
     * 되살려도 되살리지 않는다.
     */
    void hide(UUID teamId);

    /** 되살린 모임의 일정을 캘린더에 다시 보인다. */
    void unhide(UUID teamId);

    /** 완전 삭제 — 모임 일정을 모두 지운다. */
    void purge(UUID teamId);

    /**
     * 멤버이 들어왔다 — 멤버 모두의 일정(기념일)에 이 사람을 참여자로 넣고, 멤버 모두에게 묻는 일정 조율(시간 투표)에서 물어본 사람이 된다. 들어오기·가입 신청 받기·자동 받기가 멤버 줄을 넣은 같은
     * 트랜잭션에서 부른다.
     */
    void memberJoined(UUID teamId, UUID userId);

    /**
     * 모임이 끝났다(보관) — 일정은 그대로 보이고, 끝나지 않은 일정 조율(시간 투표)은 그만둔다. 끝나는 날 작업이 모임을 끝낸 같은
     * 트랜잭션에서 부른다. 삭제 대기로 가는 갈래는 {@link #hide}가 같은 일을 한다.
     */
    void archived(UUID teamId);
}
