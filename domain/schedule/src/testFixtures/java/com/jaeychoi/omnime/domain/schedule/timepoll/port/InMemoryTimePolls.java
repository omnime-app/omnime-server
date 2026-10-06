package com.jaeychoi.omnime.domain.schedule.timepoll.port;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollAnswer;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCell;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCloseReason;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollMember;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollStatus;

/** 시간 투표 저장소 대역. 잠금은 그냥 읽기다 — 시험은 한 줄로 돈다. {@link #locks}로 잠근 횟수를 본다. */
public final class InMemoryTimePolls implements TimePolls {

    private static final Set<TimePollStatus> LIVE = EnumSet.of(TimePollStatus.OPEN, TimePollStatus.CLOSED);
    private static final Set<TimePollStatus> ENDED = EnumSet.of(TimePollStatus.CANCELED, TimePollStatus.EXPIRED);

    private final Map<UUID, TimePoll> polls = new LinkedHashMap<>();
    private final Map<UUID, List<TimePollMember>> members = new HashMap<>();
    private final Map<UUID, Map<UUID, Set<TimePollCell>>> cells = new HashMap<>();

    /** 잠근 투표 id, 잠근 차례. */
    public final List<UUID> locks = new ArrayList<>();

    @Override
    public void create(TimePoll poll, List<TimePollMember> asked) {
        polls.put(poll.id(), poll);
        members.put(poll.id(), new ArrayList<>(asked));
    }

    @Override
    public Optional<TimePoll> find(UUID pollId) {
        return Optional.ofNullable(polls.get(pollId));
    }

    @Override
    public Optional<TimePoll> lock(UUID pollId) {
        locks.add(pollId);
        return find(pollId);
    }

    @Override
    public List<TimePollMember> membersOf(UUID pollId) {
        return List.copyOf(members.getOrDefault(pollId, List.of()));
    }

    @Override
    public Map<UUID, List<TimePollMember>> membersOf(Collection<UUID> pollIds) {
        Map<UUID, List<TimePollMember>> found = new HashMap<>();
        pollIds.forEach(id -> found.put(id, membersOf(id)));
        return found;
    }

    @Override
    public Map<UUID, Set<TimePollCell>> cellsOf(UUID pollId) {
        Map<UUID, Set<TimePollCell>> found = new HashMap<>();
        cells.getOrDefault(pollId, Map.of()).forEach((user, painted) -> {
            if (!painted.isEmpty()) {
                found.put(user, Set.copyOf(painted));
            }
        });
        return found;
    }

    @Override
    public void answer(UUID pollId, UUID userId, TimePollAnswer answer, Set<TimePollCell> painted, Instant at) {
        List<TimePollMember> asked = members.get(pollId);
        int index = indexOf(asked, userId);
        if (index < 0) {
            throw new IllegalStateException("not asked: " + userId);
        }
        TimePollMember before = asked.get(index);
        asked.set(index, new TimePollMember(userId, before.joinedVia(), answer, at));
        cells.computeIfAbsent(pollId, id -> new HashMap<>()).put(userId, new LinkedHashSet<>(painted));
    }

    @Override
    public void close(UUID pollId, TimePollCloseReason reason, Instant at) {
        polls.computeIfPresent(pollId, (id, poll) -> poll.isOpen() ? poll.closed(reason, at) : poll);
    }

    @Override
    public void decide(UUID pollId, UUID scheduleId, Instant at) {
        polls.computeIfPresent(
                pollId, (id, poll) -> poll.status() == TimePollStatus.CLOSED ? poll.decided(scheduleId, at) : poll);
    }

    @Override
    public void cancel(UUID pollId, Instant at) {
        polls.computeIfPresent(pollId, (id, poll) -> LIVE.contains(poll.status()) ? poll.canceled(at) : poll);
    }

    @Override
    public void changeDeadline(UUID pollId, Instant deadlineAt, Instant at) {
        polls.computeIfPresent(pollId, (id, poll) -> poll.isOpen() ? poll.rescheduled(deadlineAt, at) : poll);
    }

    @Override
    public void remind(UUID pollId, Instant at) {
        polls.computeIfPresent(pollId, (id, poll) -> poll.isOpen() ? poll.reminded(at) : poll);
    }

    @Override
    public List<TimePoll> ofTeam(UUID teamId, UUID userId, Instant endedSince) {
        return polls.values().stream()
                .filter(poll -> poll.teamId().equals(teamId))
                .filter(poll -> indexOf(members.get(poll.id()), userId) >= 0)
                .filter(poll -> LIVE.contains(poll.status())
                        || (ENDED.contains(poll.status()) && !poll.updatedAt().isBefore(endedSince)))
                .sorted(Comparator.comparing(TimePoll::deadlineAt).thenComparing(TimePoll::id))
                .toList();
    }

    @Override
    public List<TimePoll> pendingFor(UUID userId) {
        return polls.values().stream()
                .filter(TimePoll::isOpen)
                .filter(poll -> members.get(poll.id()).stream()
                        .anyMatch(member -> member.userId().equals(userId) && member.pending()))
                .sorted(Comparator.comparing(TimePoll::deadlineAt).thenComparing(TimePoll::id))
                .toList();
    }

    /** 시험이 상태를 바꿔 둔다(닫힘은 아직 유스케이스가 없다). */
    public void put(TimePoll poll) {
        polls.put(poll.id(), poll);
    }

    private static int indexOf(List<TimePollMember> asked, UUID userId) {
        for (int index = 0; index < asked.size(); index++) {
            if (asked.get(index).userId().equals(userId)) {
                return index;
            }
        }
        return -1;
    }
}
