package com.jaeychoi.omnime.domain.schedule.team.poll;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** 일어난 일을 "갈래 받는사람" 꼴로 적어 둔다. */
final class RecordingTeamTimePollEvents implements TeamTimePollEvents {

    final List<String> seen = new ArrayList<>();

    @Override
    public void asked(TimePoll poll, List<UUID> askedUserIds) {
        askedUserIds.forEach(user -> seen.add("asked " + user));
    }
}
