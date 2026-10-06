package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TeamTimePollEvents;

/** 일어난 일을 "갈래 받는사람" 꼴로 적어 둔다(만든 사람에게 가는 일은 "갈래 투표id"). */
final class RecordingTeamTimePollEvents implements TeamTimePollEvents {

    final List<String> seen = new ArrayList<>();

    @Override
    public void asked(TimePoll poll, List<UUID> askedUserIds) {
        askedUserIds.forEach(user -> seen.add("asked " + user));
    }

    @Override
    public void allAnswered(TimePoll poll) {
        seen.add("allAnswered " + poll.id());
    }

    @Override
    public void missed(TimePoll poll, List<UUID> missedUserIds) {
        missedUserIds.forEach(user -> seen.add("missed " + user));
    }

    @Override
    public void reminded(TimePoll poll, List<UUID> pendingUserIds, Instant at) {
        pendingUserIds.forEach(user -> seen.add("reminded " + user));
    }

    @Override
    public void decided(TimePoll poll, Schedule schedule, List<UUID> askedUserIds) {
        askedUserIds.forEach(user -> seen.add("decided " + user));
    }

    @Override
    public void canceled(TimePoll poll, List<UUID> askedUserIds) {
        askedUserIds.forEach(user -> seen.add("canceled " + user));
    }

    @Override
    public void deadlinePassed(TimePoll poll) {
        seen.add("deadlinePassed " + poll.id());
    }

    @Override
    public void nudged(TimePoll poll, Instant at) {
        seen.add("nudged " + poll.id());
    }

    @Override
    public void expired(TimePoll poll) {
        seen.add("expired " + poll.id());
    }
}
