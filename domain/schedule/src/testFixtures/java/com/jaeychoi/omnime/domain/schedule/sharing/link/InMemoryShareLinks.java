package com.jaeychoi.omnime.domain.schedule.sharing.link;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/**
 * 초대 링크 대역. 잠금은 이 객체 하나로 흉내낸다 — 실제 어댑터의 일정 행 잠금이 지키는 "센 뒤 넣기"의 원자성은 실제 DB를 띄우는
 * 시험({@code JdbcShareLinksTest})이 본다.
 */
public final class InMemoryShareLinks implements ShareLinks {

    private final InMemoryScheduleRepository schedules;
    private final InMemoryScheduleMembers members;
    private final Map<UUID, Stored> links = new LinkedHashMap<>();

    private record Stored(ShareLink link, String token) {}

    public InMemoryShareLinks(InMemoryScheduleRepository schedules, InMemoryScheduleMembers members) {
        this.schedules = schedules;
        this.members = members;
    }

    @Override
    public synchronized Optional<ShareLink> findByTokenHash(byte[] tokenHash) {
        return links.values().stream()
                .filter(stored -> Arrays.equals(ShareLinkTokens.hash(stored.token()), tokenHash))
                .map(Stored::link)
                .findFirst();
    }

    @Override
    public synchronized List<IssuedShareLink> liveLinksOf(UUID scheduleId, Instant now) {
        return links.values().stream()
                .filter(stored -> stored.link().scheduleId().equals(scheduleId))
                .filter(stored -> stored.link().isLiveAt(now))
                .sorted(Comparator.comparing(stored -> stored.link().createdAt()))
                .map(stored -> new IssuedShareLink(
                        stored.link(), stored.token(), joinedVia(stored.link().id())))
                .toList();
    }

    @Override
    public synchronized Map<UUID, LiveLinkSpan> liveLinkSpansOf(Collection<UUID> scheduleIds, Instant now) {
        Map<UUID, LiveLinkSpan> spans = new HashMap<>();
        links.values().stream()
                .map(Stored::link)
                .filter(link -> scheduleIds.contains(link.scheduleId()) && link.isLiveAt(now))
                .forEach(link -> spans.merge(
                        link.scheduleId(),
                        new LiveLinkSpan(link.expiresAt()),
                        (left, right) -> left.untilRevoked() || right.untilRevoked()
                                ? new LiveLinkSpan(null)
                                : new LiveLinkSpan(
                                        left.until().isAfter(right.until()) ? left.until() : right.until())));
        return spans;
    }

    @Override
    public synchronized Map<UUID, String> labelsOf(UUID scheduleId) {
        Map<UUID, String> labels = new HashMap<>();
        links.values().stream()
                .map(Stored::link)
                .filter(link -> link.scheduleId().equals(scheduleId) && link.label() != null)
                .forEach(link -> labels.put(link.id(), link.label()));
        return labels;
    }

    @Override
    public synchronized int joinedVia(UUID linkId) {
        return (int) members.all().stream()
                .filter(member -> linkId.equals(member.joinedVia()))
                .count();
    }

    /** 링크 행을 지운다 — 정리 작업이 오래된 링크를 치운 것처럼. */
    public synchronized void forget(UUID linkId) {
        links.remove(linkId);
    }

    @Override
    public synchronized <T> Optional<T> locked(UUID scheduleId, Function<LockedSharing, T> work) {
        return schedules.findById(scheduleId).map(schedule -> work.apply(new Locked(schedule)));
    }

    @Override
    public synchronized int deleteEndedBefore(Instant before) {
        List<UUID> doomed = links.values().stream()
                .map(Stored::link)
                .filter(link -> (link.expiresAt() != null && link.expiresAt().isBefore(before))
                        || (link.revokedAt() != null && link.revokedAt().isBefore(before)))
                .map(ShareLink::id)
                .toList();
        doomed.forEach(links::remove);
        return doomed.size();
    }

    private final class Locked implements LockedSharing {

        private final Schedule schedule;

        private Locked(Schedule schedule) {
            this.schedule = schedule;
        }

        @Override
        public UUID scheduleId() {
            return schedule.id();
        }

        @Override
        public UUID ownerId() {
            return schedule.userId();
        }

        @Override
        public boolean readOnly() {
            return schedule.isReadOnly();
        }

        @Override
        public int memberCount() {
            return members.membersOf(schedule.id()).size();
        }

        @Override
        public Optional<ScheduleRole> memberRoleOf(UUID userId) {
            return members.find(schedule.id(), userId).map(member -> member.role());
        }

        @Override
        public int joinedVia(UUID linkId) {
            return InMemoryShareLinks.this.joinedVia(linkId);
        }

        @Override
        public int liveLinkCount(Instant now) {
            return liveLinksOf(schedule.id(), now).size();
        }

        @Override
        public Optional<ShareLink> link(UUID linkId) {
            return Optional.ofNullable(links.get(linkId)).map(Stored::link).filter(link -> link.scheduleId()
                    .equals(schedule.id()));
        }

        @Override
        public List<IssuedShareLink> liveLinks(Instant now) {
            return liveLinksOf(schedule.id(), now);
        }

        @Override
        public void changeLink(
                UUID linkId,
                ScheduleRole role,
                String label,
                HiddenFields hidden,
                Integer maxJoins,
                Instant expiresAt) {
            Stored stored = links.get(linkId);
            ShareLink link = stored.link();
            links.put(
                    linkId,
                    new Stored(
                            new ShareLink(
                                    link.id(),
                                    link.scheduleId(),
                                    role,
                                    link.createdBy(),
                                    link.createdAt(),
                                    expiresAt,
                                    link.revokedAt(),
                                    maxJoins,
                                    label,
                                    hidden),
                            stored.token()));
        }

        @Override
        public int sharedScheduleCountOfOwner(Instant now) {
            List<UUID> shared = new ArrayList<>();
            links.values().stream()
                    .map(Stored::link)
                    .filter(link -> link.createdBy().equals(schedule.userId()) && link.isLiveAt(now))
                    .forEach(link -> shared.add(link.scheduleId()));
            members.ownedSchedulesWithMembers(schedules, schedule.userId()).forEach(shared::add);
            return (int) shared.stream().distinct().count();
        }

        @Override
        public void insertLink(ShareLink link, String token) {
            links.put(link.id(), new Stored(link, token));
        }

        @Override
        public boolean revoke(UUID linkId, Instant now) {
            Stored stored = links.get(linkId);
            if (stored == null || stored.link().revokedAt() != null) {
                return false;
            }
            ShareLink link = stored.link();
            links.put(
                    linkId,
                    new Stored(
                            new ShareLink(
                                    link.id(),
                                    link.scheduleId(),
                                    link.role(),
                                    link.createdBy(),
                                    link.createdAt(),
                                    link.expiresAt(),
                                    now,
                                    link.maxJoins(),
                                    link.label(),
                                    link.hidden()),
                            stored.token()));
            return true;
        }

        @Override
        public boolean changeMemberRole(UUID userId, ScheduleRole role) {
            return members.changeRole(schedule.id(), userId, role);
        }

        @Override
        public boolean removeMember(UUID userId) {
            return members.remove(schedule.id(), userId);
        }

        @Override
        public int stopSharing() {
            links.values().removeIf(stored -> stored.link().scheduleId().equals(schedule.id()));
            List<UUID> people = members.membersOf(schedule.id()).stream()
                    .map(member -> member.userId())
                    .toList();
            people.forEach(userId -> members.remove(schedule.id(), userId));
            return people.size();
        }

        @Override
        public void addMember(UUID userId, ScheduleRole role, UUID viaLinkId, HiddenFields hidden, Instant now) {
            members.join(schedule.id(), userId, role, viaLinkId, hidden);
        }
    }
}
