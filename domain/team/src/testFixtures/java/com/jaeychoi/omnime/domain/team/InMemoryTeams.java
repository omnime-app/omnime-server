package com.jaeychoi.omnime.domain.team;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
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
import java.util.function.Function;
import java.util.function.Predicate;

import com.jaeychoi.omnime.domain.team.invite.InviteDenialReason;
import com.jaeychoi.omnime.domain.team.invite.InviteSecrets;
import com.jaeychoi.omnime.domain.team.invite.IssuedTeamInvite;
import com.jaeychoi.omnime.domain.team.invite.TeamInvite;
import com.jaeychoi.omnime.domain.team.join.JoinRequestStatus;
import com.jaeychoi.omnime.domain.team.join.TeamJoinRequest;

/**
 * 시험 전용 인메모리 저장소. 잠금은 이 객체 하나로 줄 세우고, 일하다 예외가 나면 트랜잭션처럼 되돌린다. 세는 규칙은 Postgres
 * 구현과 같다 — 삭제 대기는 세지 않고, 기다리는 신청은 진행 중인 모임의 것만 내 모임 수에 든다.
 */
public final class InMemoryTeams implements Teams {

    private record StoredInvite(TeamInvite invite, String token, byte[] tokenHash, String code, byte[] codeDigest) {}

    private record Denial(UUID teamId, UUID userId, int generation) {}

    private Map<UUID, Team> teams = new LinkedHashMap<>();
    private Map<UUID, List<TeamMember>> members = new HashMap<>();
    private Map<UUID, StoredInvite> invites = new HashMap<>();
    private Map<UUID, TeamJoinRequest> requests = new LinkedHashMap<>();
    private Map<Denial, InviteDenialReason> denials = new HashMap<>();
    private Map<UUID, Instant> endingNoticed = new HashMap<>();
    private Runnable beforeNextLock = () -> {};
    private final Set<UUID> hidden = new HashSet<>();

    @Override
    public synchronized Optional<TeamState> read(UUID teamId) {
        return Optional.ofNullable(teams.get(teamId)).map(team -> new View(teamId));
    }

    @Override
    public synchronized Optional<TeamInvite> findInviteByTokenHash(byte[] tokenHash) {
        return invites.values().stream()
                .filter(stored -> Arrays.equals(stored.tokenHash(), tokenHash))
                .map(StoredInvite::invite)
                .findFirst();
    }

    @Override
    public synchronized Optional<TeamInvite> findInviteByCodeDigest(byte[] codeDigest) {
        return invites.values().stream()
                .filter(stored -> Arrays.equals(stored.codeDigest(), codeDigest))
                .map(StoredInvite::invite)
                .findFirst();
    }

    @Override
    public synchronized Optional<TeamJoinRequest> findRequest(UUID requestId) {
        return Optional.ofNullable(requests.get(requestId));
    }

    @Override
    public synchronized List<TeamState> teamsOf(UUID userId) {
        return members.entrySet().stream()
                .filter(entry -> !hidden.contains(entry.getKey()))
                .flatMap(entry -> entry.getValue().stream()
                        .filter(member -> member.userId().equals(userId)))
                .sorted(Comparator.comparing(TeamMember::joinedAt))
                .map(member -> (TeamState) new View(member.teamId()))
                .toList();
    }

    /** 운영자가 숨긴 것처럼 — {@link #teamsOf}에서 빠진다. */
    public synchronized void hide(UUID teamId) {
        hidden.add(teamId);
    }

    @Override
    public synchronized List<TeamJoinRequest> pendingRequestsBy(UUID userId) {
        return requests.values().stream()
                .filter(request -> request.userId().equals(userId) && request.isPending())
                .sorted(Comparator.comparing(TeamJoinRequest::createdAt))
                .toList();
    }

    @Override
    public synchronized List<TeamOverview> overviewsOf(Collection<UUID> teamIds) {
        return teamIds.stream()
                .distinct()
                .filter(teams::containsKey)
                .map(View::new)
                .map(view -> new TeamOverview(view.team(), view.ownerId(), view.memberCount()))
                .toList();
    }

    @Override
    public synchronized <T> T lockedUser(UUID userId, Function<LockedUser, T> work) {
        return transaction(() -> work.apply(new LockedUser() {
            @Override
            public UUID userId() {
                return userId;
            }

            @Override
            public int teamCount() {
                return countOf(userId);
            }

            @Override
            public boolean inviteCodeTaken(byte[] codeDigest) {
                return codeTaken(codeDigest);
            }

            @Override
            public void insertTeam(Team team, TeamMember owner, TeamInvite invite, InviteSecrets secrets) {
                teams.put(team.id(), team);
                members.put(team.id(), new ArrayList<>(List.of(owner)));
                store(invite, secrets);
            }
        }));
    }

    @Override
    public synchronized List<UUID> endingNoticeDue(Instant now, Duration lead, int limit) {
        return due(
                team -> team.endingSoonAt(now, lead) && !team.endsAt().equals(endingNoticed.get(team.id())),
                Comparator.comparing(Team::endsAt),
                limit);
    }

    @Override
    public synchronized List<UUID> endDue(Instant now, int limit) {
        return due(team -> team.endReachedAt(now), Comparator.comparing(Team::endsAt), limit);
    }

    @Override
    public synchronized List<UUID> purgeDue(Instant now, int limit) {
        return due(team -> team.purgeDueAt(now), Comparator.comparing(Team::purgeAt), limit);
    }

    @Override
    public synchronized <T> Optional<T> locked(UUID teamId, Collection<UUID> userIds, Function<LockedTeam, T> work) {
        Runnable change = beforeNextLock;
        beforeNextLock = () -> {};
        change.run();
        if (!teams.containsKey(teamId)) {
            return Optional.empty();
        }
        Set<UUID> lockedUsers = Set.copyOf(userIds);
        return Optional.ofNullable(transaction(() -> work.apply(new Locked(teamId, lockedUsers))));
    }

    /** 이 객체 하나로 줄 세우므로 "남이 잡고 있음"은 일어나지 않는다 — 그 갈래는 Postgres 시험이 본다. */
    @Override
    public synchronized <T> Optional<T> lockedIfFree(UUID teamId, Function<LockedTeam, T> work) {
        return locked(teamId, List.of(), work);
    }

    @Override
    public synchronized <T> Optional<T> lockedIfFreeEvenIfHidden(UUID teamId, Function<LockedTeam, T> work) {
        return locked(teamId, List.of(), work);
    }

    @Override
    public synchronized List<TeamOverview> hiddenOwnedBy(UUID userId) {
        return members.entrySet().stream()
                .filter(entry -> hidden.contains(entry.getKey()))
                .filter(entry -> entry.getValue().stream()
                        .anyMatch(member -> member.userId().equals(userId) && member.role() == TeamRole.OWNER))
                .map(entry -> new View(entry.getKey()))
                .map(view -> new TeamOverview(view.team(), view.ownerId(), view.memberCount()))
                .toList();
    }

    // ---- 시험이 상태를 보고 바꾸는 자리 ----

    public synchronized Team team(UUID teamId) {
        return teams.get(teamId);
    }

    /** 모임 칸을 바로 바꾼다 — 끝남·삭제 대기 같은, 아직 유스케이스가 없는 상태를 만들 때 쓴다. */
    public synchronized void put(Team team) {
        teams.put(team.id(), team);
    }

    /**
     * 다음 잠금이 모임을 읽기 직전에 한 번 돈다. 찾을 때와 잠글 때 사이에 누가 모임을 바꾼 상황 — 잠근 뒤 다시 읽어 건너뛰는지 — 을
     * 만들 때 쓴다.
     */
    public synchronized void beforeNextLock(Runnable change) {
        beforeNextLock = change;
    }

    public synchronized List<TeamMember> members(UUID teamId) {
        return List.copyOf(members.getOrDefault(teamId, List.of()));
    }

    public synchronized List<TeamJoinRequest> requests(UUID teamId) {
        return requests.values().stream()
                .filter(request -> request.teamId().equals(teamId))
                .toList();
    }

    public synchronized Optional<InviteDenialReason> denial(UUID teamId, UUID userId, int generation) {
        return Optional.ofNullable(denials.get(new Denial(teamId, userId, generation)));
    }

    @Override
    public synchronized int teamCountOf(UUID userId) {
        return countOf(userId);
    }

    // ---- 안쪽 ----

    private interface Work<T> {
        T run();
    }

    private <T> T transaction(Work<T> work) {
        Map<UUID, Team> teamsBefore = new LinkedHashMap<>(teams);
        Map<UUID, List<TeamMember>> membersBefore = new HashMap<>();
        members.forEach((id, list) -> membersBefore.put(id, new ArrayList<>(list)));
        Map<UUID, StoredInvite> invitesBefore = new HashMap<>(invites);
        Map<UUID, TeamJoinRequest> requestsBefore = new LinkedHashMap<>(requests);
        Map<Denial, InviteDenialReason> denialsBefore = new HashMap<>(denials);
        Map<UUID, Instant> endingNoticedBefore = new HashMap<>(endingNoticed);
        try {
            return work.run();
        } catch (RuntimeException failure) {
            teams = teamsBefore;
            members = membersBefore;
            invites = invitesBefore;
            requests = requestsBefore;
            denials = denialsBefore;
            endingNoticed = endingNoticedBefore;
            throw failure;
        }
    }

    private List<UUID> due(Predicate<Team> condition, Comparator<Team> order, int limit) {
        return teams.values().stream()
                .filter(condition)
                .sorted(order)
                .limit(limit)
                .map(Team::id)
                .toList();
    }

    private int countOf(UUID userId) {
        long memberships = members.entrySet().stream()
                .filter(entry -> teams.get(entry.getKey()).status() != TeamStatus.PENDING_DELETE)
                .filter(entry ->
                        entry.getValue().stream().anyMatch(m -> m.userId().equals(userId)))
                .count();
        long pending = requests.values().stream()
                .filter(request -> request.userId().equals(userId) && request.isPending())
                .filter(request -> teams.get(request.teamId()).status() == TeamStatus.ACTIVE)
                .count();
        return (int) (memberships + pending);
    }

    private boolean codeTaken(byte[] codeDigest) {
        return invites.values().stream().anyMatch(stored -> Arrays.equals(stored.codeDigest(), codeDigest));
    }

    private void store(TeamInvite invite, InviteSecrets secrets) {
        invites.put(
                invite.teamId(),
                new StoredInvite(
                        invite,
                        secrets.token().value(),
                        secrets.tokenHash(),
                        secrets.code().value(),
                        secrets.codeDigest()));
    }

    /** 잠그지 않은 읽기. 부를 때마다 지금 값을 본다. */
    private class View implements TeamState {

        final UUID teamId;

        View(UUID teamId) {
            this.teamId = teamId;
        }

        @Override
        public Team team() {
            synchronized (InMemoryTeams.this) {
                return teams.get(teamId);
            }
        }

        @Override
        public UUID ownerId() {
            return members().stream()
                    .filter(member -> member.role() == TeamRole.OWNER)
                    .map(TeamMember::userId)
                    .findFirst()
                    .orElseThrow();
        }

        @Override
        public Optional<TeamRole> roleOf(UUID userId) {
            return members().stream()
                    .filter(member -> member.userId().equals(userId))
                    .map(TeamMember::role)
                    .findFirst();
        }

        @Override
        public int memberCount() {
            return members().size();
        }

        @Override
        public List<TeamMember> members() {
            synchronized (InMemoryTeams.this) {
                return members.getOrDefault(teamId, List.of()).stream()
                        .sorted(Comparator.comparing((TeamMember member) -> member.role() != TeamRole.OWNER)
                                .thenComparing(TeamMember::joinedAt))
                        .toList();
            }
        }

        @Override
        public Optional<TeamInvite> invite() {
            synchronized (InMemoryTeams.this) {
                return Optional.ofNullable(invites.get(teamId)).map(StoredInvite::invite);
            }
        }

        @Override
        public Optional<IssuedTeamInvite> revealInvite() {
            synchronized (InMemoryTeams.this) {
                return Optional.ofNullable(invites.get(teamId))
                        .map(stored -> new IssuedTeamInvite(stored.invite(), stored.token(), stored.code()));
            }
        }

        @Override
        public int joinedWith(int generation) {
            return (int) members().stream()
                    .filter(member -> Integer.valueOf(generation).equals(member.joinedGeneration()))
                    .count();
        }

        @Override
        public boolean denied(UUID userId, int generation) {
            synchronized (InMemoryTeams.this) {
                return denials.containsKey(new Denial(teamId, userId, generation));
            }
        }

        @Override
        public Optional<TeamJoinRequest> pendingRequestOf(UUID userId) {
            return pendingRequests().stream()
                    .filter(request -> request.userId().equals(userId))
                    .findFirst();
        }

        @Override
        public List<TeamJoinRequest> pendingRequests() {
            synchronized (InMemoryTeams.this) {
                return requests.values().stream()
                        .filter(request -> request.teamId().equals(teamId) && request.isPending())
                        .sorted(Comparator.comparing(TeamJoinRequest::createdAt))
                        .toList();
            }
        }

        @Override
        public Optional<TeamJoinRequest> request(UUID requestId) {
            synchronized (InMemoryTeams.this) {
                return Optional.ofNullable(requests.get(requestId))
                        .filter(request -> request.teamId().equals(teamId));
            }
        }

        @Override
        public int teamCountOf(UUID userId) {
            synchronized (InMemoryTeams.this) {
                return countOf(userId);
            }
        }
    }

    /** 잠근 모임. 잠그지 않은 사람의 모임 수를 세면 실패한다 — 실제 구현에서 한도를 넘는 길이다. */
    private final class Locked extends View implements LockedTeam {

        private final Set<UUID> lockedUsers;

        Locked(UUID teamId, Set<UUID> lockedUsers) {
            super(teamId);
            this.lockedUsers = lockedUsers;
        }

        @Override
        public int teamCountOf(UUID userId) {
            if (!lockedUsers.contains(userId)) {
                throw new IllegalStateException("counted the teams of a user that is not locked: " + userId);
            }
            return super.teamCountOf(userId);
        }

        @Override
        public void save(Team team) {
            teams.put(teamId, team);
        }

        @Override
        public void addMember(TeamMember member) {
            if (roleOf(member.userId()).isPresent()) {
                throw new IllegalStateException("already a member: " + member.userId());
            }
            members.computeIfAbsent(teamId, id -> new ArrayList<>()).add(member);
        }

        @Override
        public boolean removeMember(UUID userId, TeamLeaveReason reason, Instant now) {
            return members.getOrDefault(teamId, new ArrayList<>())
                    .removeIf(member -> member.userId().equals(userId));
        }

        @Override
        public void changeRole(UUID userId, TeamRole role) {
            List<TeamMember> list = members.get(teamId);
            for (int i = 0; i < list.size(); i++) {
                TeamMember member = list.get(i);
                if (member.userId().equals(userId)) {
                    list.set(i, new TeamMember(teamId, userId, role, member.joinedAt(), member.joinedGeneration()));
                }
            }
            long owners = list.stream().filter(m -> m.role() == TeamRole.OWNER).count();
            if (owners > 1) {
                throw new IllegalStateException("a team has one owner");
            }
        }

        @Override
        public void deny(UUID userId, int generation, InviteDenialReason reason, Instant now) {
            denials.putIfAbsent(new Denial(teamId, userId, generation), reason);
        }

        @Override
        public void insertRequest(TeamJoinRequest request) {
            if (pendingRequestOf(request.userId()).isPresent()) {
                throw new IllegalStateException("already pending: " + request.userId());
            }
            requests.put(request.id(), request);
        }

        @Override
        public boolean decide(UUID requestId, JoinRequestStatus status, UUID decidedBy, Instant now) {
            TeamJoinRequest request = requests.get(requestId);
            if (request == null || !request.teamId().equals(teamId) || !request.isPending()) {
                return false;
            }
            requests.put(
                    requestId,
                    new TeamJoinRequest(
                            requestId,
                            teamId,
                            request.userId(),
                            request.inviteGeneration(),
                            status,
                            request.createdAt(),
                            now,
                            decidedBy));
            return true;
        }

        @Override
        public int declinePendingRequests(UUID decidedBy, Instant now) {
            int declined = 0;
            for (TeamJoinRequest request : pendingRequests()) {
                if (decide(request.id(), JoinRequestStatus.DECLINED, decidedBy, now)) {
                    declined++;
                }
            }
            return declined;
        }

        @Override
        public void writeInvite(TeamInvite invite, InviteSecrets secrets) {
            store(invite, secrets);
        }

        @Override
        public boolean revokeInvite(Instant now) {
            StoredInvite stored = invites.get(teamId);
            if (stored == null || stored.invite().revokedAt() != null) {
                return false;
            }
            TeamInvite invite = stored.invite();
            invites.put(
                    teamId,
                    new StoredInvite(
                            new TeamInvite(
                                    teamId,
                                    invite.generation(),
                                    invite.issuedBy(),
                                    invite.issuedAt(),
                                    invite.expiresAt(),
                                    now),
                            stored.token(),
                            stored.tokenHash(),
                            stored.code(),
                            stored.codeDigest()));
            return true;
        }

        @Override
        public boolean inviteCodeTaken(byte[] codeDigest) {
            return codeTaken(codeDigest);
        }

        @Override
        public boolean markEndingNoticed(Instant endsAt) {
            return !endsAt.equals(endingNoticed.put(teamId, endsAt));
        }

        /** 지움 표시는 없는 모임과 같다 — 저장소가 보이는 모임 조건으로 거르는 것처럼 읽히지 않게 지운다. */
        @Override
        public void purge(Instant now) {
            teams.remove(teamId);
            members.remove(teamId);
            invites.remove(teamId);
            requests.values().removeIf(request -> request.teamId().equals(teamId));
            denials.keySet().removeIf(denial -> denial.teamId().equals(teamId));
            endingNoticed.remove(teamId);
        }
    }
}
