package com.jaeychoi.omnime.domain.schedule.team;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * 모임 일정에 일어난 일을 받는 곳 — 알림을 보내는 쪽({@code app:api})이 구현한다. 유스케이스는 바꾼 트랜잭션 안에서 부르고, 구현은
 * 커밋된 뒤에 보낸다. 받는 사람을 고르는 일(한 일을 한 사람 빼기)도 구현의 몫이다.
 *
 * <p>날짜·시간·장소가 바뀐 소식은 여기가 아니라 {@link com.jaeychoi.omnime.domain.schedule.team.reconfirm.TeamScheduleChangeNotices}로
 * 간다.
 */
public interface TeamScheduleEvents {

    /** 아무에게도 알리지 않는다. 알림을 잇지 않은 조립과 시험에 쓴다. */
    TeamScheduleEvents NONE = new TeamScheduleEvents() {
        @Override
        public void requested(ScheduleTeam team, List<TeamScheduleRequest> invites) {}

        @Override
        public void declined(ScheduleTeam team, TeamScheduleRequest answer) {}

        @Override
        public void rejoined(ScheduleTeam team, TeamScheduleRequest invite) {}

        @Override
        public void left(ScheduleTeam team, UUID userId, Instant at) {}

        @Override
        public void applied(ScheduleTeam team, TeamScheduleRequest application) {}

        @Override
        public void applicationDecided(ScheduleTeam team, TeamScheduleRequest application) {}

        @Override
        public void deleted(ScheduleTeam team, String title, UUID actor, List<UUID> members, Instant at) {}

        @Override
        public void managerAssigned(ScheduleTeam team, Instant at) {}
    };

    /** 만든 사람이 참여를 요청했다 — 요청 받은 사람마다. 요청을 보낸 사람은 {@code team.ownerId()}다. */
    void requested(ScheduleTeam team, List<TeamScheduleRequest> invites);

    /**
     * 못 간다고 했다 — 일정 주인에게. 참여 요청에 못 가요, 또는 계열 다시 묻기에 못 가요(일정에서 빠지지만 "나갔어요"가 아니라
     * 이것이다). 회차 다시 묻기의 못 가요는 오지 않는다.
     *
     * @param answer 거절로 닫힌 응답 줄(참여 요청 또는 계열 다시 묻기)
     */
    void declined(ScheduleTeam team, TeamScheduleRequest answer);

    /** 못 간다고 했거나 답 없이 닫힌 사람이 참여로 바꿨다 — 일정 주인에게. */
    void rejoined(ScheduleTeam team, TeamScheduleRequest invite);

    /** 참여자가 일정에서 나갔다 — 일정 주인에게. 기념일에서 빼기는 오지 않는다. */
    void left(ScheduleTeam team, UUID userId, Instant at);

    /** 참여를 신청했다(다시 낸 신청 포함) — 일정 주인에게. */
    void applied(ScheduleTeam team, TeamScheduleRequest application);

    /** 일정 주인이 신청을 받았거나({@code ACCEPTED}) 거절했다({@code DECLINED}) — 신청한 사람에게. */
    void applicationDecided(ScheduleTeam team, TeamScheduleRequest application);

    /**
     * 일정 주인이 모임 일정을 지웠다 — 참여자에게. 일정은 이미 없으므로 제목을 함께 넘긴다.
     *
     * @param members 지우기 전의 참여자(주인 제외)
     */
    void deleted(ScheduleTeam team, String title, UUID actor, List<UUID> members, Instant at);

    /** 모임을 떠난 사람의 일정을 넘겨받았다 — 새 관리자({@code team.ownerId()})에게. */
    void managerAssigned(ScheduleTeam team, Instant at);
}
