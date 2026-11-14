package com.jaeychoi.omnime.domain.team;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import com.jaeychoi.omnime.domain.team.join.TeamJoinRequest;

/**
 * 시험 전용 모임 사건 창구. 받은 사건을 받은 차례대로 한 줄씩 적는다 — {@code <사건>:<받는 사람들>} 꼴이라 시험이 누구에게 무엇이
 * 갔는지를 문자열로 견준다. 받는 사람이 여럿이면 쉼표로 잇고, {@code actor}가 있으면 {@code <사건>:<actor>><받는 사람들>}이다. 여러
 * 스레드가 함께 적어도 된다 — 여러 대가 같은 정기 작업을 함께 도는 시험이 쓴다.
 */
public final class RecordingTeamEvents implements TeamEvents {

    private final List<String> events = new CopyOnWriteArrayList<>();

    /** 받은 사건 차례대로. */
    public List<String> events() {
        return List.copyOf(events);
    }

    public void clear() {
        events.clear();
    }

    @Override
    public void joinRequested(Team team, UUID ownerId, TeamJoinRequest request) {
        events.add("joinRequested:" + ownerId + "<" + request.userId());
    }

    @Override
    public void joinApproved(Team team, TeamJoinRequest request) {
        events.add("joinApproved:" + request.userId());
    }

    @Override
    public void joinDeclined(Team team, TeamJoinRequest request) {
        events.add("joinDeclined:" + request.userId());
    }

    @Override
    public void memberJoined(Team team, UUID ownerId, TeamMember member) {
        events.add("memberJoined:" + ownerId + "<" + member.userId());
    }

    @Override
    public void memberRemoved(Team team, UUID memberId, Instant removedAt) {
        events.add("memberRemoved:" + memberId);
    }

    @Override
    public void ownerChanged(Team team, UUID newOwnerId, Instant changedAt) {
        events.add("ownerChanged:" + newOwnerId);
    }

    @Override
    public void deleted(Team team, UUID actor, List<UUID> members) {
        events.add("deleted:" + actor + ">" + joined(members));
    }

    @Override
    public void restored(Team team, UUID actor, List<UUID> members) {
        events.add("restored:" + actor + ">" + joined(members));
    }

    @Override
    public void restoreExcluded(Team team, List<UUID> excluded) {
        events.add("restoreExcluded:" + joined(excluded));
    }

    @Override
    public void ending(Team team, List<UUID> members) {
        events.add("ending:" + joined(members));
    }

    private static String joined(List<UUID> users) {
        return String.join(",", users.stream().map(UUID::toString).toList());
    }
}
