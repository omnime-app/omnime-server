package com.jaeychoi.omnime.domain.schedule.sharing;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/** 함께하는 사람 대역. 소유자는 일정 대역에서 읽는다 — 실제 저장소도 {@code schedules.user_id}를 본다. */
public final class InMemoryScheduleMembers implements ScheduleMembers {

    private final InMemoryScheduleRepository schedules;
    private final Map<Key, ScheduleMember> members = new LinkedHashMap<>();
    private final Map<UUID, LastEdit> lastEdits = new HashMap<>();
    public final Map<UUID, String> nicknames = new HashMap<>();
    /** 종류 id → 성격. 소유자 종류의 성격을 셈할 때 일정의 종류로 찾는다. */
    public final Map<UUID, String> categoryTypes = new HashMap<>();

    private record Key(UUID scheduleId, UUID userId) {}

    public InMemoryScheduleMembers(InMemoryScheduleRepository schedules) {
        this.schedules = schedules;
    }

    /** 링크로 들어온 것처럼 멤버를 넣는다. */
    public ScheduleMember join(UUID scheduleId, UUID userId, ScheduleRole role) {
        return join(scheduleId, userId, role, null, HiddenFields.none());
    }

    /** 그 링크로 들어온 것처럼, 링크의 가릴 칸을 옮겨 적어 넣는다. */
    public ScheduleMember join(UUID scheduleId, UUID userId, ScheduleRole role, UUID viaLinkId, HiddenFields hidden) {
        ScheduleMember member =
                new ScheduleMember(scheduleId, userId, role, null, List.of(), Instant.EPOCH, viaLinkId, hidden);
        members.put(new Key(scheduleId, userId), member);
        return member;
    }

    @Override
    public Optional<ScheduleAccess> accessOf(UUID scheduleId, UUID userId) {
        return schedules.findById(scheduleId).flatMap(schedule -> {
            if (schedule.userId().equals(userId)) {
                return Optional.of(new ScheduleAccess(scheduleId, userId, ScheduleRole.OWNER));
            }
            return Optional.ofNullable(members.get(new Key(scheduleId, userId)))
                    .map(member -> new ScheduleAccess(scheduleId, schedule.userId(), member.role()));
        });
    }

    @Override
    public Optional<ScheduleMember> find(UUID scheduleId, UUID userId) {
        return Optional.ofNullable(members.get(new Key(scheduleId, userId)));
    }

    @Override
    public List<ScheduleMember> membersOf(UUID scheduleId) {
        return members.values().stream()
                .filter(member -> member.scheduleId().equals(scheduleId))
                .toList();
    }

    @Override
    public List<ScheduleMember> joinedBy(UUID userId) {
        return members.values().stream()
                .filter(member -> member.userId().equals(userId))
                .toList();
    }

    @Override
    public Map<UUID, Integer> countsOf(Collection<UUID> scheduleIds) {
        Map<UUID, Integer> counts = new HashMap<>();
        members.values().stream()
                .filter(member -> scheduleIds.contains(member.scheduleId()))
                .forEach(member -> counts.merge(member.scheduleId(), 1, Integer::sum));
        return counts;
    }

    @Override
    public Map<UUID, String> ownerCategoryTypesOf(Collection<UUID> scheduleIds) {
        Map<UUID, String> types = new HashMap<>();
        scheduleIds.forEach(id -> schedules
                .findById(id)
                .map(schedule -> categoryTypes.get(schedule.categoryId()))
                .ifPresent(type -> types.put(id, type)));
        return types;
    }

    @Override
    public void savePreferences(
            UUID scheduleId, UUID userId, UUID categoryId, List<Integer> reminderMinutesBeforeList) {
        members.computeIfPresent(
                new Key(scheduleId, userId),
                (key, member) -> new ScheduleMember(
                        scheduleId,
                        userId,
                        member.role(),
                        categoryId,
                        reminderMinutesBeforeList,
                        member.joinedAt(),
                        member.joinedVia(),
                        member.hidden()));
    }

    /** 자리를 바꾼다. 멤버가 아니면 거짓이다. */
    public boolean changeRole(UUID scheduleId, UUID userId, ScheduleRole role) {
        return members.computeIfPresent(new Key(scheduleId, userId), (key, member) -> member.withRole(role)) != null;
    }

    @Override
    public boolean remove(UUID scheduleId, UUID userId) {
        return members.remove(new Key(scheduleId, userId)) != null;
    }

    @Override
    public void copyMembers(UUID fromScheduleId, UUID toScheduleId) {
        for (ScheduleMember member : new ArrayList<>(membersOf(fromScheduleId))) {
            members.putIfAbsent(
                    new Key(toScheduleId, member.userId()),
                    new ScheduleMember(
                            toScheduleId,
                            member.userId(),
                            member.role(),
                            member.categoryId(),
                            member.reminderMinutesBeforeList(),
                            member.joinedAt(),
                            member.joinedVia(),
                            member.hidden()));
        }
    }

    @Override
    public void markEdited(UUID scheduleId, UUID userId, Instant at) {
        lastEdits.put(scheduleId, new LastEdit(userId, at));
    }

    /** 일정을 저장한 횟수를 버전으로 흉내낸다 — 실제 행의 {@code @Version}처럼 내용이 바뀔 때마다 오른다. */
    @Override
    public Optional<Long> versionOf(UUID scheduleId) {
        return schedules.findById(scheduleId).map(schedule -> schedules.saved().stream()
                .filter(saved -> saved.id().equals(scheduleId))
                .count());
    }

    @Override
    public Optional<LastEdit> lastEditOf(UUID scheduleId) {
        return Optional.ofNullable(lastEdits.get(scheduleId));
    }

    @Override
    public Map<UUID, String> nicknamesOf(Collection<UUID> userIds) {
        Map<UUID, String> found = new HashMap<>();
        userIds.forEach(id -> {
            if (nicknames.containsKey(id)) {
                found.put(id, nicknames.get(id));
            }
        });
        return found;
    }

    /** 모든 일정의 함께하는 사람. 링크 대역이 링크로 들어온 수를 셀 때 쓴다. */
    public List<ScheduleMember> all() {
        return List.copyOf(members.values());
    }

    /** 그 소유자의 일정 중 함께하는 사람이 있는 것. 링크 대역이 공유 중인 일정 수를 셀 때 쓴다. */
    public List<UUID> ownedSchedulesWithMembers(InMemoryScheduleRepository repository, UUID ownerId) {
        return members.values().stream()
                .map(ScheduleMember::scheduleId)
                .distinct()
                .filter(id -> repository
                        .findById(id)
                        .map(schedule -> schedule.userId().equals(ownerId))
                        .orElse(false))
                .toList();
    }
}
