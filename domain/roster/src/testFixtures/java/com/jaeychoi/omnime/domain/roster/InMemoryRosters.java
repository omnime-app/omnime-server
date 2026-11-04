package com.jaeychoi.omnime.domain.roster;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/** 근무표 저장소의 인메모리 대역. 잠금은 메서드 하나의 동기화로 대신한다. */
public class InMemoryRosters implements Rosters {

    private final Map<UUID, Roster> rosters = new LinkedHashMap<>();
    private final Set<UUID> deleted = new HashSet<>();
    private final Map<UUID, Map<UUID, RosterMember>> members = new LinkedHashMap<>();
    private final Map<UUID, List<DayDemand>> dayDemands = new LinkedHashMap<>();
    private final Map<UUID, Map<Integer, List<RosterAssignment>>> assignments = new LinkedHashMap<>();
    private final Map<UUID, Map<Integer, Map<CellKey, UUID>>> links = new LinkedHashMap<>();
    private final Map<UUID, Map<Integer, Map<CellKey, UUID>>> swapIds = new LinkedHashMap<>();
    private final Map<UUID, Map<UUID, Integer>> firstPublished = new LinkedHashMap<>();
    private final Set<UUID> dueNotified = new HashSet<>();

    /** 게시가 근무표 밖에서 하는 정리(고르지 않은 대안 지우기) — 계산 저장소 대역을 건다. 비면 아무것도 하지 않는다. */
    public volatile java.util.function.Consumer<UUID> onPublish = rosterId -> {};

    /**
     * 요청 하나가 근무표를 잠그기 바로 전 — 그 사이에 끼어드는 다른 일(마감에 닫는 정기 작업)을 건다. 비면 아무것도 하지 않는다. 정기 작업의
     * {@link #lockedIfFree}에는 걸리지 않는다.
     */
    public volatile java.util.function.Consumer<UUID> beforeLock = rosterId -> {};

    @Override
    public synchronized void insert(Roster roster, List<RosterMember> initialMembers, List<DayDemand> demands) {
        rosters.put(roster.id(), roster);
        Map<UUID, RosterMember> byMember = new LinkedHashMap<>();
        initialMembers.forEach(member -> byMember.put(member.memberId(), member));
        members.put(roster.id(), byMember);
        dayDemands.put(roster.id(), new ArrayList<>(demands));
        assignments.put(roster.id(), new LinkedHashMap<>());
    }

    /**
     * 시험용 — 근무 멤버 번호의 회원 번호. 근무 멤버 번호는 근무표마다 새로 받는 UUID라 모든 근무표에서 찾아도 하나뿐이다. 없으면 비어 있다.
     */
    public synchronized Optional<UUID> accountOfMember(UUID memberId) {
        return members.values().stream()
                .map(rows -> rows.get(memberId))
                .filter(java.util.Objects::nonNull)
                .filter(member -> !member.guest())
                .map(RosterMember::accountId)
                .findFirst();
    }

    @Override
    public synchronized Optional<Roster> find(UUID rosterId) {
        return deleted.contains(rosterId) ? Optional.empty() : Optional.ofNullable(rosters.get(rosterId));
    }

    @Override
    public synchronized List<RosterSummary> listByTeam(UUID teamId) {
        return rosters.values().stream()
                .filter(roster -> roster.teamId().equals(teamId) && !deleted.contains(roster.id()))
                .sorted(Comparator.comparing(Roster::startDate).reversed())
                .map(roster -> new RosterSummary(roster, (int) members.get(roster.id()).values().stream()
                        .filter(member -> !member.left())
                        .count()))
                .toList();
    }

    @Override
    public synchronized Optional<RosterSnapshot> snapshot(UUID rosterId) {
        return find(rosterId).map(this::snapshotOf);
    }

    @Override
    public synchronized Optional<RosterSnapshot> publishedSnapshot(UUID rosterId) {
        return find(rosterId).map(roster -> snapshotOf(roster, roster.publishedRevision()));
    }

    @Override
    public synchronized Map<UUID, ScheduledShift> shiftsOfSchedules(Collection<UUID> scheduleIds) {
        Map<UUID, ScheduledShift> found = new HashMap<>();
        links.forEach((rosterId, byRevision) -> {
            Roster roster = rosters.get(rosterId);
            if (deleted.contains(rosterId)) {
                return;
            }
            byRevision.entrySet().stream()
                    .filter(entry -> entry.getKey() <= roster.publishedRevision())
                    .sorted(Map.Entry.comparingByKey())
                    .forEach(entry -> entry.getValue().forEach((key, scheduleId) -> {
                        if (!scheduleIds.contains(scheduleId)) {
                            return;
                        }
                        RosterAssignment cell = assignments.get(rosterId).get(entry.getKey()).stream()
                                .filter(candidate -> candidate.key().equals(key))
                                .findFirst()
                                .orElseThrow();
                        found.put(
                                scheduleId,
                                new ScheduledShift(
                                        scheduleId,
                                        rosterId,
                                        roster.teamId(),
                                        roster.title(),
                                        roster.rules().shift(cell.shiftId()),
                                        roster.rules()
                                                .position(cell.positionId())
                                                .orElse(null),
                                        cell.memberId(),
                                        members.get(rosterId)
                                                .get(cell.memberId())
                                                .accountId(),
                                        cell.date()));
                    }));
        });
        return found;
    }

    @Override
    public synchronized <T> Optional<T> locked(UUID rosterId, Function<LockedRoster, T> work) {
        beforeLock.accept(rosterId);
        return lockedNow(rosterId, work);
    }

    @Override
    public synchronized <T> Optional<T> lockedIfFree(UUID rosterId, Function<LockedRoster, T> work) {
        return lockedNow(rosterId, work);
    }

    private <T> Optional<T> lockedNow(UUID rosterId, Function<LockedRoster, T> work) {
        if (find(rosterId).isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(work.apply(new Locked(rosterId)));
    }

    @Override
    public synchronized List<UUID> requestsClosingBy(Instant now, UUID after, int limit) {
        return requesting(roster -> !roster.requestDeadline().isAfter(now), after, limit);
    }

    @Override
    public synchronized List<UUID> requestsDueBy(Instant dueAt, UUID after, int limit) {
        return requesting(
                roster -> !roster.requestDeadline().isAfter(dueAt) && !dueNotified.contains(roster.id()), after, limit);
    }

    private List<UUID> requesting(java.util.function.Predicate<Roster> due, UUID after, int limit) {
        return rosters.values().stream()
                .filter(roster -> !deleted.contains(roster.id()))
                .filter(roster -> roster.status() == RosterStatus.REQUESTING && roster.requestDeadline() != null)
                .filter(due)
                .map(Roster::id)
                .sorted()
                .filter(id -> after == null || id.compareTo(after) > 0)
                .limit(limit)
                .toList();
    }

    @Override
    public synchronized PublishedNeighbours.Accounts neighbours(
            UUID teamId, UUID rosterId, LocalDate from, LocalDate to) {
        List<PublishedNeighbours.AccountShift> shifts = new ArrayList<>();
        Map<UUID, Set<LocalDate>> covered = new HashMap<>();
        for (Roster roster : rosters.values()) {
            if (!roster.teamId().equals(teamId)
                    || roster.id().equals(rosterId)
                    || deleted.contains(roster.id())
                    || !roster.isPublished()) {
                continue;
            }
            // 다른 근무표의 근무 멤버 번호는 이 근무표에서 뜻이 없다 — 회원 번호로 낸다(저장소와 같다).
            Map<UUID, UUID> working = new HashMap<>();
            members.get(roster.id()).values().stream()
                    .filter(member -> !member.left() && !member.guest())
                    .forEach(member -> working.put(member.memberId(), member.accountId()));
            assignments.get(roster.id()).getOrDefault(roster.publishedRevision(), List.of()).stream()
                    .filter(cell -> working.containsKey(cell.memberId()))
                    .filter(cell -> !cell.date().isBefore(from) && !cell.date().isAfter(to))
                    .forEach(cell -> shifts.add(new PublishedNeighbours.AccountShift(
                            roster.id(),
                            working.get(cell.memberId()),
                            cell.date(),
                            roster.rules().shift(cell.shiftId()))));
            working.values().forEach(userId -> roster.startDate()
                    .datesUntil(roster.endDate().plusDays(1))
                    .filter(date -> !date.isBefore(from) && !date.isAfter(to))
                    .forEach(date -> covered.computeIfAbsent(userId, any -> new HashSet<>())
                            .add(date)));
        }
        return new PublishedNeighbours.Accounts(shifts, covered);
    }

    @Override
    public synchronized Set<UUID> rostersWithMember(UUID teamId, UUID userId) {
        Set<UUID> found = new HashSet<>();
        rosters.values().stream()
                .filter(roster -> roster.teamId().equals(teamId) && !deleted.contains(roster.id()))
                .filter(roster -> members.get(roster.id()).values().stream()
                        .anyMatch(row -> row.isAccount(userId) && !row.left()))
                .forEach(roster -> found.add(roster.id()));
        return found;
    }

    /** 게시된 revision의 "바뀐 칸" 표시 — 근무 바꾸기 저장소 대역이 읽는다. */
    public synchronized Map<CellKey, UUID> swapMarks(UUID rosterId) {
        Roster roster = rosters.get(rosterId);
        if (roster == null || deleted.contains(rosterId)) {
            return Map.of();
        }
        return Map.copyOf(swapIds.getOrDefault(rosterId, Map.of()).getOrDefault(roster.publishedRevision(), Map.of()));
    }

    /** 시험이 칸을 바로 심는다. */
    public synchronized void putAssignments(UUID rosterId, int revision, List<RosterAssignment> cells) {
        assignments
                .get(rosterId)
                .computeIfAbsent(revision, any -> new ArrayList<>())
                .addAll(cells);
    }

    private RosterSnapshot snapshotOf(Roster roster) {
        return snapshotOf(roster, roster.draftRevision());
    }

    private RosterSnapshot snapshotOf(Roster roster, int revision) {
        return new RosterSnapshot(
                roster,
                List.copyOf(members.get(roster.id()).values()),
                List.copyOf(dayDemands.get(roster.id())),
                List.copyOf(assignments.get(roster.id()).getOrDefault(revision, List.of())));
    }

    private final class Locked implements LockedRoster {

        private final UUID rosterId;

        private Locked(UUID rosterId) {
            this.rosterId = rosterId;
        }

        @Override
        public RosterSnapshot snapshot() {
            return snapshotOf(rosters.get(rosterId));
        }

        @Override
        public void saveMember(RosterMember member, Instant now) {
            RosterMember before = members.get(rosterId).get(member.memberId());
            if (before != null && before.left()) {
                firstPublished.getOrDefault(rosterId, new HashMap<>()).remove(member.memberId());
            }
            members.get(rosterId).put(member.memberId(), member);
        }

        @Override
        public void updateTitleAndDetails(String title, RosterDetails details, Instant now) {
            rosters.put(rosterId, rosters.get(rosterId).withTitleAndDetails(title, details, now));
        }

        @Override
        public int markLeft(UUID memberId, int draftRevision, LocalDate from, LeftReason reason, Instant now) {
            RosterMember row = members.get(rosterId).get(memberId);
            // 저장소처럼 빠진 때는 처음 한 번만 적는다(이미 빠진 줄이면 그대로).
            members.get(rosterId).put(memberId, row.left() ? row : row.withLeft(now, reason));
            List<RosterAssignment> draft = cells(draftRevision);
            int before = draft.size();
            draft.removeIf(
                    cell -> cell.memberId().equals(memberId) && !cell.date().isBefore(from));
            if (before != draft.size()) {
                draftChanged();
            }
            return before - draft.size();
        }

        @Override
        public void markRemovedRowTeamLeft(UUID memberId) {
            RosterMember row = members.get(rosterId).get(memberId);
            if (row != null && row.removed()) {
                members.get(rosterId).put(memberId, row.withLeft(row.leftAt(), LeftReason.TEAM_LEFT));
            }
        }

        @Override
        public void replacePairs(List<com.jaeychoi.omnime.domain.roster.rules.Pair> pairs, Instant now) {
            Roster roster = rosters.get(rosterId);
            rosters.put(rosterId, roster.withRules(roster.rules().withPairs(pairs)));
        }

        @Override
        public void removeMember(UUID memberId, int draftRevision, Instant now) {
            members.get(rosterId).remove(memberId);
            // 외래 키(CASCADE)처럼 그 사람이 든 짝도 사라진다.
            Roster roster = rosters.get(rosterId);
            rosters.put(
                    rosterId,
                    roster.withRules(roster.rules()
                            .withPairs(roster.rules().pairs().stream()
                                    .filter(pair -> !pair.involves(memberId))
                                    .toList())));
            firstPublished.getOrDefault(rosterId, new HashMap<>()).remove(memberId);
            if (cells(draftRevision).removeIf(cell -> cell.memberId().equals(memberId))) {
                draftChanged();
            }
        }

        @Override
        public void replaceDayDemand(LocalDate date, List<DayDemand> entries, Instant now) {
            List<DayDemand> all = dayDemands.get(rosterId);
            all.removeIf(entry -> entry.date().equals(date));
            all.addAll(entries);
        }

        @Override
        public void replaceDays(int revision, Collection<MemberDay> days, List<RosterAssignment> cells, Instant now) {
            List<RosterAssignment> all = cells(revision);
            all.removeIf(cell -> days.contains(new MemberDay(cell.memberId(), cell.date())));
            all.addAll(cells);
            marks(revision).keySet().removeIf(key -> days.contains(new MemberDay(key.memberId(), key.date())));
            draftChanged();
        }

        @Override
        public int setWaived(int revision, Collection<CellKey> keys, boolean waived, Instant now) {
            List<RosterAssignment> all = cells(revision);
            int changed = 0;
            for (int i = 0; i < all.size(); i++) {
                if (keys.contains(all.get(i).key())) {
                    all.set(i, all.get(i).withWaived(waived));
                    changed++;
                }
            }
            if (changed > 0) {
                draftChanged();
            }
            return changed;
        }

        @Override
        public void convertGuest(UUID memberId, UUID accountId, Instant now) {
            RosterMember guest = members.get(rosterId).get(memberId);
            members.get(rosterId)
                    .put(
                            memberId,
                            new RosterMember(
                                    memberId,
                                    accountId,
                                    null,
                                    guest.positionIds(),
                                    guest.weeklyMaxDays(),
                                    guest.joined(),
                                    guest.leftAt(),
                                    guest.leftReason()));
        }

        @Override
        public int markForced(int revision, Collection<CellKey> keys, Instant now) {
            List<RosterAssignment> all = cells(revision);
            int changed = 0;
            for (int i = 0; i < all.size(); i++) {
                if (keys.contains(all.get(i).key())) {
                    all.set(i, all.get(i).withForced(true));
                    changed++;
                }
            }
            Roster roster = rosters.get(rosterId);
            if (changed > 0 && revision == roster.publishedRevision() + 1) {
                draftChanged();
            }
            return changed;
        }

        @Override
        public void linkSchedules(Map<CellKey, UUID> scheduleIds, Instant now) {
            int revision = rosters.get(rosterId).publishedRevision();
            Set<CellKey> present =
                    cells(revision).stream().map(RosterAssignment::key).collect(java.util.stream.Collectors.toSet());
            Map<CellKey, UUID> linked = links.computeIfAbsent(rosterId, any -> new HashMap<>())
                    .computeIfAbsent(revision, any -> new HashMap<>());
            scheduleIds.forEach((key, scheduleId) -> {
                if (present.contains(key)) {
                    linked.put(key, scheduleId);
                }
            });
        }

        @Override
        public void updateStatus(RosterStatus status, Instant now) {
            rosters.put(rosterId, rosters.get(rosterId).withStatus(status, now));
        }

        @Override
        public List<LinkedCell> linkedCells(int revision) {
            Map<CellKey, UUID> linked = links.getOrDefault(rosterId, Map.of()).getOrDefault(revision, Map.of());
            Map<CellKey, UUID> marks = marks(revision);
            return cells(revision).stream()
                    .map(cell -> new LinkedCell(cell, linked.get(cell.key()), marks.get(cell.key())))
                    .toList();
        }

        @Override
        public Map<CellKey, UUID> retiredSchedules() {
            Roster roster = rosters.get(rosterId);
            Map<Integer, Map<CellKey, UUID>> byRevision = links.getOrDefault(rosterId, Map.of());
            Map<CellKey, UUID> current = byRevision.getOrDefault(roster.publishedRevision(), Map.of());
            Map<CellKey, UUID> found = new HashMap<>();
            byRevision.entrySet().stream()
                    .filter(entry -> entry.getKey() < roster.publishedRevision())
                    .sorted(Map.Entry.comparingByKey())
                    .forEach(entry -> entry.getValue().forEach((key, scheduleId) -> {
                        if (scheduleId != null && !current.containsValue(scheduleId)) {
                            found.put(key, scheduleId);
                        }
                    }));
            return found;
        }

        @Override
        public void republish(
                int revision,
                List<RosterAssignment> published,
                Map<CellKey, UUID> scheduleIds,
                Map<CellKey, UUID> swapMarks,
                Collection<MemberDay> draftDays,
                List<RosterAssignment> draftCells,
                Instant now) {
            List<RosterAssignment> draft = new ArrayList<>(cells(revision));
            Map<CellKey, UUID> draftMarks = new HashMap<>(marks(revision));
            draft.removeIf(cell -> draftDays.contains(new MemberDay(cell.memberId(), cell.date())));
            draftMarks.keySet().removeIf(key -> draftDays.contains(new MemberDay(key.memberId(), key.date())));
            draft.addAll(draftCells);
            draftCells.forEach(cell -> {
                if (swapMarks.containsKey(cell.key())) {
                    draftMarks.put(cell.key(), swapMarks.get(cell.key()));
                }
            });
            List<RosterAssignment> next = cells(revision + 1);
            next.clear();
            next.addAll(draft);
            marks(revision + 1).clear();
            marks(revision + 1).putAll(draftMarks);
            List<RosterAssignment> current = cells(revision);
            current.clear();
            current.addAll(published);
            marks(revision).clear();
            marks(revision).putAll(swapMarks);
            links.computeIfAbsent(rosterId, any -> new HashMap<>()).put(revision, new HashMap<>(scheduleIds));
            Roster roster = rosters.get(rosterId);
            rosters.put(
                    rosterId,
                    new Roster(
                            roster.id(),
                            roster.teamId(),
                            roster.title(),
                            roster.startDate(),
                            roster.endDate(),
                            roster.mode(),
                            roster.status(),
                            roster.requestDeadline(),
                            roster.rules(),
                            roster.templateId(),
                            revision,
                            roster.createdBy(),
                            roster.createdAt(),
                            now,
                            roster.timezone(),
                            roster.details(),
                            roster.appliedReminders(),
                            roster.draftVersion() + (draftDays.isEmpty() ? 0 : 1)));
        }

        @Override
        public void publish(
                int revision,
                ZoneId timezone,
                Map<CellKey, UUID> scheduleIds,
                List<Integer> appliedReminders,
                Instant now) {
            links.computeIfAbsent(rosterId, any -> new HashMap<>()).put(revision, new HashMap<>(scheduleIds));
            Roster roster = rosters.get(rosterId);
            rosters.put(
                    rosterId,
                    new Roster(
                            roster.id(),
                            roster.teamId(),
                            roster.title(),
                            roster.startDate(),
                            roster.endDate(),
                            roster.mode(),
                            RosterStatus.PUBLISHED,
                            roster.requestDeadline(),
                            roster.rules(),
                            roster.templateId(),
                            revision,
                            roster.createdBy(),
                            roster.createdAt(),
                            now,
                            roster.timezone() != null ? roster.timezone() : timezone,
                            roster.details(),
                            appliedReminders,
                            roster.draftVersion()));
            List<RosterAssignment> next = cells(revision + 1);
            next.clear();
            next.addAll(cells(revision));
            marks(revision + 1).clear();
            marks(revision + 1).putAll(marks(revision));
            onPublish.accept(rosterId);
        }

        @Override
        public Set<UUID> markMembersPublished(int revision) {
            Map<UUID, Integer> marked = firstPublished.computeIfAbsent(rosterId, any -> new HashMap<>());
            Set<UUID> first = new LinkedHashSet<>();
            members.get(rosterId).values().stream()
                    .filter(member -> !member.left())
                    .map(RosterMember::memberId)
                    .forEach(memberId -> {
                        if (!marked.containsKey(memberId)) {
                            marked.put(memberId, revision);
                            first.add(memberId);
                        }
                    });
            return first;
        }

        @Override
        public void updateRequestDeadline(Instant deadline, Instant now) {
            rosters.put(rosterId, rosters.get(rosterId).withRequestDeadline(deadline, now));
            dueNotified.remove(rosterId);
        }

        @Override
        public boolean markRequestsDueNotified(Instant now) {
            return dueNotified.add(rosterId);
        }

        @Override
        public void softDelete(Instant now) {
            deleted.add(rosterId);
        }

        /** 다듬기 칸이 바뀌었다 — 다듬기 번호를 올린다(JdbcRosters와 같다). */
        private void draftChanged() {
            Roster roster = rosters.get(rosterId);
            rosters.put(
                    rosterId,
                    new Roster(
                            roster.id(),
                            roster.teamId(),
                            roster.title(),
                            roster.startDate(),
                            roster.endDate(),
                            roster.mode(),
                            roster.status(),
                            roster.requestDeadline(),
                            roster.rules(),
                            roster.templateId(),
                            roster.publishedRevision(),
                            roster.createdBy(),
                            roster.createdAt(),
                            roster.updatedAt(),
                            roster.timezone(),
                            roster.details(),
                            roster.appliedReminders(),
                            roster.draftVersion() + 1));
        }

        private List<RosterAssignment> cells(int revision) {
            return assignments.get(rosterId).computeIfAbsent(revision, any -> new ArrayList<>());
        }

        private Map<CellKey, UUID> marks(int revision) {
            return swapIds.computeIfAbsent(rosterId, any -> new HashMap<>())
                    .computeIfAbsent(revision, any -> new HashMap<>());
        }
    }
}
