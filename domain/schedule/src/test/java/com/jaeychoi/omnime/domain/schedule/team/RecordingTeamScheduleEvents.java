package com.jaeychoi.omnime.domain.schedule.team;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** 일어난 일을 "갈래 받는사람·한사람" 꼴로 적어 둔다 — 시험이 무엇이 누구에게 갔는지 본다. */
final class RecordingTeamScheduleEvents implements TeamScheduleEvents {

    final List<String> seen = new ArrayList<>();

    @Override
    public void requested(ScheduleTeam team, List<TeamScheduleRequest> invites) {
        invites.forEach(invite -> seen.add("requested " + invite.userId()));
    }

    @Override
    public void declined(ScheduleTeam team, TeamScheduleRequest invite) {
        seen.add("declined " + invite.userId());
    }

    @Override
    public void rejoined(ScheduleTeam team, TeamScheduleRequest invite) {
        seen.add("rejoined " + invite.userId());
    }

    @Override
    public void left(ScheduleTeam team, UUID userId, Instant at) {
        seen.add("left " + userId);
    }

    @Override
    public void applied(ScheduleTeam team, TeamScheduleRequest application) {
        seen.add("applied " + application.userId());
    }

    @Override
    public void applicationDecided(ScheduleTeam team, TeamScheduleRequest application) {
        seen.add("decided " + application.userId() + " " + application.status());
    }

    @Override
    public void deleted(ScheduleTeam team, String title, UUID actor, List<UUID> members, Instant at) {
        seen.add("deleted " + title + " by " + actor + " to " + members);
    }

    @Override
    public void managerAssigned(ScheduleTeam team, Instant at) {
        seen.add("manager " + team.scheduleId() + " " + team.ownerId());
    }
}
