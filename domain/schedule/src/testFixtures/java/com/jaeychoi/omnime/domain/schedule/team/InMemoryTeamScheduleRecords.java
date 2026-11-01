package com.jaeychoi.omnime.domain.schedule.team;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Consumer;

/** 모임 일정 기록 대역. 시험이 일정을 모임 일정으로 바로 만들 수도 있다({@link #attach(UUID, UUID, UUID, TeamAudience, boolean)}). */
public final class InMemoryTeamScheduleRecords implements TeamScheduleRecords {

    private final Map<UUID, ScheduleTeam> teams = new HashMap<>();
    private final Map<UUID, TeamScheduleRequest> requests = new LinkedHashMap<>();
    private final Map<UUID, Set<Skip>> skips = new HashMap<>();
    private final Map<UUID, Map<UUID, Instant>> dismissals = new HashMap<>();

    /** 이 사람이 이 일정의 멤버인가 — 대역은 멤버 줄을 모르므로 시험이 멤버 대역을 잇는다({@link #involving}·{@link #inCalendarOf}가 쓴다). */
    public BiPredicate<UUID, UUID> memberships = (scheduleId, userId) -> false;

    /** 완전 삭제가 일정 행을 지울 때 — 시험이 일정 대역을 잇는다. */
    public Consumer<UUID> scheduleDeleter = scheduleId -> {};

    private record Skip(UUID userId, LocalDate occurrenceDate) {}

    /** 이 일정을 모임 일정으로. */
    public ScheduleTeam attach(UUID scheduleId, UUID ownerId, UUID teamId, TeamAudience audience, boolean applyOpen) {
        return attach(scheduleId, ownerId, teamId, audience, applyOpen, TeamCategoryType.PLAIN);
    }

    /** 이 일정을 그 성격의 모임 일정으로 — 이 설정 전의 기록처럼 참여자도 고친다. */
    public ScheduleTeam attach(
            UUID scheduleId,
            UUID ownerId,
            UUID teamId,
            TeamAudience audience,
            boolean applyOpen,
            TeamCategoryType categoryType) {
        return attach(scheduleId, ownerId, teamId, audience, applyOpen, categoryType, true);
    }

    /** 이 일정을 그 성격의 모임 일정으로, 참여자 편집을 정해서. */
    public ScheduleTeam attach(
            UUID scheduleId,
            UUID ownerId,
            UUID teamId,
            TeamAudience audience,
            boolean applyOpen,
            TeamCategoryType categoryType,
            boolean participantsCanEdit) {
        ScheduleTeam team = new ScheduleTeam(
                scheduleId, ownerId, teamId, audience, applyOpen, null, categoryType, null, participantsCanEdit);
        teams.put(scheduleId, team);
        return team;
    }

    /** 모임이 삭제 대기에 들어간 것처럼 숨긴다. */
    public void hide(UUID scheduleId, Instant at) {
        ScheduleTeam team = teams.get(scheduleId);
        teams.put(
                scheduleId,
                new ScheduleTeam(
                        team.scheduleId(),
                        team.ownerId(),
                        team.teamId(),
                        team.audience(),
                        team.applyOpen(),
                        at,
                        team.categoryType(),
                        team.handedOverAt(),
                        team.participantsCanEdit()));
    }

    /** 주인이 바뀌었다 — 주인 넘기기 대역이 부른다. */
    public void owner(UUID scheduleId, UUID ownerId, Instant at) {
        teams.put(scheduleId, teams.get(scheduleId).handedOverTo(ownerId, at));
    }

    /** 일정 하나가 지워졌다 — 딸린 응답 줄·빠짐도 함께(DB의 CASCADE처럼). */
    public void forget(UUID scheduleId) {
        teams.remove(scheduleId);
        requests.values().removeIf(request -> request.scheduleId().equals(scheduleId));
        skips.remove(scheduleId);
        dismissals.remove(scheduleId);
    }

    /** 모임 일정 전부 — 다른 대역이 훑을 때. */
    public List<ScheduleTeam> allTeams() {
        return List.copyOf(teams.values());
    }

    @Override
    public Optional<ScheduleTeam> teamOf(UUID scheduleId) {
        return Optional.ofNullable(teams.get(scheduleId));
    }

    @Override
    public Map<UUID, ScheduleTeam> teamsOf(Collection<UUID> scheduleIds) {
        Map<UUID, ScheduleTeam> found = new HashMap<>();
        scheduleIds.forEach(id -> teamOf(id).ifPresent(team -> found.put(id, team)));
        return found;
    }

    @Override
    public void attach(ScheduleTeam team) {
        teams.put(team.scheduleId(), team);
    }

    @Override
    public List<ScheduleTeam> ofTeam(UUID teamId, TeamCategoryType type) {
        return teams.values().stream()
                .filter(team -> team.teamId().equals(teamId) && team.categoryType() == type)
                .toList();
    }

    @Override
    public List<ScheduleTeam> ofTeam(UUID teamId) {
        return teams.values().stream()
                .filter(team -> team.teamId().equals(teamId))
                .toList();
    }

    @Override
    public List<ScheduleTeam> involving(UUID teamId, UUID userId) {
        return ofTeam(teamId).stream()
                .filter(team -> team.ownerId().equals(userId)
                        || memberships.test(team.scheduleId(), userId)
                        || !requestsOf(team.scheduleId(), userId).isEmpty()
                        || !skipsOf(team.scheduleId(), userId).isEmpty())
                .toList();
    }

    /** 이 대역은 지운 일정을 모른다 — 근무표에 이어진 모임 칸 전부다. */
    @Override
    public List<UUID> ofRoster(UUID rosterId) {
        return teams.values().stream()
                .filter(team -> rosterId.equals(team.rosterId()))
                .map(ScheduleTeam::scheduleId)
                .toList();
    }

    /** 이 대역은 지운 일정을 모른다(일정 저장소의 대역이 지움을 든다). */
    @Override
    public List<UUID> deletedInvolving(UUID teamId, UUID userId) {
        return List.of();
    }

    @Override
    public List<ScheduleTeam> inCalendarOf(UUID userId, Collection<UUID> teamIds) {
        return teams.values().stream()
                .filter(team -> teamIds.contains(team.teamId()) && !team.isHidden() && !team.isShift())
                .filter(team -> team.ownerId().equals(userId) || memberships.test(team.scheduleId(), userId))
                .toList();
    }

    /** 모임이 삭제 대기·운영자 숨김이 된 것처럼(저장소는 모임 상태를 조인한다) — 그 모임 일정을 숨긴 일정으로 읽게 한다. */
    public void hideTeam(UUID teamId, Instant at) {
        ofTeam(teamId).stream().filter(team -> !team.isHidden()).forEach(team -> hide(team.scheduleId(), at));
    }

    /** 모임이 다시 보이게 된 것처럼. */
    public void unhideTeam(UUID teamId) {
        ofTeam(teamId)
                .forEach(team -> teams.put(
                        team.scheduleId(),
                        new ScheduleTeam(
                                team.scheduleId(),
                                team.ownerId(),
                                team.teamId(),
                                team.audience(),
                                team.applyOpen(),
                                null,
                                team.categoryType(),
                                team.handedOverAt(),
                                team.participantsCanEdit())));
    }

    @Override
    public int deleteTeam(UUID teamId) {
        List<ScheduleTeam> doomed = ofTeam(teamId);
        doomed.forEach(team -> {
            forget(team.scheduleId());
            scheduleDeleter.accept(team.scheduleId());
        });
        return doomed.size();
    }

    @Override
    public Set<UUID> ownedOfTypes(UUID ownerId, Set<TeamCategoryType> types) {
        Set<UUID> found = new HashSet<>();
        teams.values().stream()
                .filter(team ->
                        team.ownerId().equals(ownerId) && types.contains(team.categoryType()) && !team.isHidden())
                .forEach(team -> found.add(team.scheduleId()));
        return found;
    }

    /** 이 일정의 응답 줄 전부 — 시험이 결과를 볼 때. */
    public List<TeamScheduleRequest> all(UUID scheduleId) {
        return requestsFor(scheduleId);
    }

    @Override
    public Map<UUID, List<TeamScheduleRequest>> requestsOf(Collection<UUID> scheduleIds, UUID userId) {
        Map<UUID, List<TeamScheduleRequest>> found = new HashMap<>();
        requests.values().stream()
                .filter(request -> scheduleIds.contains(request.scheduleId())
                        && request.userId().equals(userId))
                .forEach(request -> found.computeIfAbsent(request.scheduleId(), ignored -> new ArrayList<>())
                        .add(request));
        return found;
    }

    @Override
    public List<TeamScheduleRequest> requestsFor(UUID scheduleId) {
        return requests.values().stream()
                .filter(request -> request.scheduleId().equals(scheduleId))
                .toList();
    }

    @Override
    public Map<UUID, Integer> pendingApplicationCountsOf(Collection<UUID> scheduleIds) {
        Map<UUID, Integer> counts = new HashMap<>();
        requests.values().stream()
                .filter(request -> scheduleIds.contains(request.scheduleId())
                        && request.is(TeamRequestKind.APPLY, TeamRequestStatus.PENDING))
                .forEach(request -> counts.merge(request.scheduleId(), 1, Integer::sum));
        return counts;
    }

    @Override
    public List<TeamScheduleRequest> requestsOf(UUID scheduleId, UUID userId) {
        return requests.values().stream()
                .filter(request -> request.scheduleId().equals(scheduleId)
                        && request.userId().equals(userId))
                .toList();
    }

    @Override
    public void save(TeamScheduleRequest request) {
        requests.put(request.id(), request);
    }

    @Override
    public void delete(TeamScheduleRequest request) {
        requests.remove(request.id());
    }

    @Override
    public Set<LocalDate> skipsOf(UUID scheduleId, UUID userId) {
        Set<LocalDate> found = new HashSet<>();
        skips.getOrDefault(scheduleId, Set.of()).stream()
                .filter(skip -> skip.userId().equals(userId))
                .forEach(skip -> found.add(skip.occurrenceDate()));
        return found;
    }

    @Override
    public void skip(UUID scheduleId, UUID userId, LocalDate occurrenceDate) {
        skips.computeIfAbsent(scheduleId, ignored -> new HashSet<>()).add(new Skip(userId, occurrenceDate));
    }

    @Override
    public void clearSkips(UUID scheduleId, UUID userId) {
        skips.getOrDefault(scheduleId, new HashSet<>())
                .removeIf(skip -> skip.userId().equals(userId));
    }

    @Override
    public Map<UUID, Set<LocalDate>> skipsOf(Collection<UUID> scheduleIds, UUID userId) {
        Map<UUID, Set<LocalDate>> found = new HashMap<>();
        scheduleIds.forEach(id -> {
            Set<LocalDate> dates = skipsOf(id, userId);
            if (!dates.isEmpty()) {
                found.put(id, dates);
            }
        });
        return found;
    }

    @Override
    public Map<UUID, Map<LocalDate, Set<UUID>>> skipsFor(Collection<UUID> scheduleIds) {
        Map<UUID, Map<LocalDate, Set<UUID>>> found = new HashMap<>();
        scheduleIds.forEach(id -> skips.getOrDefault(id, Set.of())
                .forEach(skip -> found.computeIfAbsent(id, ignored -> new HashMap<>())
                        .computeIfAbsent(skip.occurrenceDate(), ignored -> new HashSet<>())
                        .add(skip.userId())));
        return found;
    }

    @Override
    public void splitOff(UUID fromScheduleId, UUID toScheduleId, LocalDate from) {
        ScheduleTeam team = teams.get(fromScheduleId);
        if (team == null) {
            return;
        }
        teams.put(
                toScheduleId,
                new ScheduleTeam(
                        toScheduleId,
                        team.ownerId(),
                        team.teamId(),
                        team.audience(),
                        team.applyOpen(),
                        team.hiddenAt(),
                        team.categoryType(),
                        team.handedOverAt(),
                        team.participantsCanEdit()));
        for (TeamScheduleRequest request : List.copyOf(requests.values())) {
            if (!request.scheduleId().equals(fromScheduleId)) {
                continue;
            }
            if (request.kind() != TeamRequestKind.RECONFIRM
                    || (request.status() == TeamRequestStatus.PENDING && request.coversSeries())) {
                TeamScheduleRequest copy = new TeamScheduleRequest(
                        UUID.randomUUID(),
                        toScheduleId,
                        request.userId(),
                        request.kind(),
                        null,
                        request.status(),
                        request.createdAt(),
                        request.decidedAt(),
                        request.decidedBy());
                requests.put(copy.id(), copy);
            } else if (request.status() == TeamRequestStatus.PENDING
                    && request.occurrenceDate() != null
                    && !request.occurrenceDate().isBefore(from)) {
                requests.put(
                        request.id(),
                        new TeamScheduleRequest(
                                request.id(),
                                toScheduleId,
                                request.userId(),
                                request.kind(),
                                request.occurrenceDate(),
                                request.status(),
                                request.createdAt(),
                                request.decidedAt(),
                                request.decidedBy()));
            }
        }
        Map<UUID, Instant> dismissed = dismissals.getOrDefault(fromScheduleId, Map.of());
        if (!dismissed.isEmpty()) {
            dismissals.computeIfAbsent(toScheduleId, ignored -> new HashMap<>()).putAll(dismissed);
        }
        Set<Skip> original = skips.getOrDefault(fromScheduleId, new HashSet<>());
        Set<Skip> moved = new HashSet<>();
        original.removeIf(skip -> {
            boolean tail = !skip.occurrenceDate().isBefore(from);
            if (tail) {
                moved.add(skip);
            }
            return tail;
        });
        if (!moved.isEmpty()) {
            skips.computeIfAbsent(toScheduleId, ignored -> new HashSet<>()).addAll(moved);
        }
    }

    @Override
    public Set<UUID> dismissedOf(Collection<UUID> scheduleIds, UUID userId) {
        Set<UUID> found = new HashSet<>();
        scheduleIds.stream()
                .filter(id -> dismissals.getOrDefault(id, Map.of()).containsKey(userId))
                .forEach(found::add);
        return found;
    }

    @Override
    public void dismiss(UUID scheduleId, UUID userId, Instant at) {
        dismissals.computeIfAbsent(scheduleId, ignored -> new HashMap<>()).putIfAbsent(userId, at);
    }

    @Override
    public void undismiss(UUID scheduleId, UUID userId) {
        dismissals.getOrDefault(scheduleId, new HashMap<>()).remove(userId);
    }

    @Override
    public void clearDismissals(UUID teamId, UUID userId) {
        ofTeam(teamId).forEach(team -> undismiss(team.scheduleId(), userId));
    }

    /** 이 사람이 이 일정을 관심 없음으로 둔 때 — 시험이 결과를 볼 때. */
    public Optional<Instant> dismissedAt(UUID scheduleId, UUID userId) {
        return Optional.ofNullable(dismissals.getOrDefault(scheduleId, Map.of()).get(userId));
    }

    /** 대역은 일정 시작을 모른다 — 기다리는 줄 전부를 id 차례로 준다. 닫을지는 유스케이스가 정한다. */
    @Override
    public List<TeamScheduleRequest> pendingStartedBy(TeamRequestKind kind, Instant at, UUID after, int limit) {
        return requests.values().stream()
                .filter(request -> request.is(kind, TeamRequestStatus.PENDING))
                .filter(request -> after == null || request.id().compareTo(after) > 0)
                .sorted(Comparator.comparing(TeamScheduleRequest::id))
                .limit(limit)
                .toList();
    }

    @Override
    public boolean expire(UUID requestId, Instant at) {
        TeamScheduleRequest request = requests.get(requestId);
        if (request == null || request.status() != TeamRequestStatus.PENDING) {
            return false;
        }
        requests.put(requestId, request.decided(TeamRequestStatus.EXPIRED, null, at));
        return true;
    }

    /** 이 일정의 회차별 빠짐 전부 — 시험이 결과를 볼 때. */
    public Map<LocalDate, Set<UUID>> skipsOf(UUID scheduleId) {
        return skipsFor(List.of(scheduleId)).getOrDefault(scheduleId, Map.of());
    }
}
