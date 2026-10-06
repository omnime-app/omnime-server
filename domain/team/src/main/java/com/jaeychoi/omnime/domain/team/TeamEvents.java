package com.jaeychoi.omnime.domain.team;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.join.TeamJoinRequest;

/**
 * 모임에서 일어난 일. 알림은 이 모듈이 모르는 일이라 {@code app:api}가 받아 보낸다.
 *
 * <p><b>유스케이스는 모임을 잠근 트랜잭션 안에서, 상태를 다 바꾼 뒤에 부른다.</b> 받는 쪽은 <b>커밋된 뒤에만</b> 보낸다 —
 * 그래야 되돌아간 내보내기나 거절이 알림으로 새지 않는다. 보내다 실패해도 바뀐 상태는 그대로다 — 받는 쪽이 삼킨다.
 *
 * <p>모임 이름은 {@link Team#name()}의 평문이다. 받는 쪽이 문구에 쓰고, 로그에 남기지 않는다.
 *
 * <p>{@code actor}를 받는 사건은 받는 사람 목록에 그 사람이 있어도 받는 쪽이 빼고 보낸다.
 */
public interface TeamEvents {

    /** 모임장이 받으면 모임에 가입 신청이 들어왔다. 모임장에게. */
    void joinRequested(Team team, UUID ownerId, TeamJoinRequest request);

    /** 가입 신청이 받아들여졌다 — 모임장이 받았거나, 들어오는 방식을 "바로"로 바꾸며 함께 받았다. 신청자에게. */
    void joinApproved(Team team, TeamJoinRequest request);

    /** 가입 신청이 거절됐다 — 모임장이 거절했거나, 모임이 삭제 대기가 되며 함께 닫혔다. 신청자에게. */
    void joinDeclined(Team team, TeamJoinRequest request);

    /** 바로 들어오기 모임에 누가 들어왔다. 모임장에게. */
    void memberJoined(Team team, UUID ownerId, TeamMember member);

    /** 모임장이 이 사람을 내보냈다. 내보내진 사람에게. */
    void memberRemoved(Team team, UUID memberId, Instant removedAt);

    /** 모임장을 넘겨받았다. 새 모임장에게. */
    void ownerChanged(Team team, UUID newOwnerId, Instant changedAt);

    /**
     * 모임장이 모임을 삭제했다(삭제 대기). 멤버에게. 혼자 남은 모임장이 나간 것과 끝나는 날 저절로 삭제된 것은 여기로 오지 않는다.
     *
     * @param team 삭제 대기가 된 모임({@link Team#deleteRequestedAt()}이 있다)
     * @param members 모임장을 포함한 멤버 전부
     */
    void deleted(Team team, UUID actor, List<UUID> members);

    /**
     * 모임장이 모임을 되살렸다. 돌아온 멤버에게.
     *
     * @param members 돌아온 멤버(모임장 포함). 한도로 빠진 사람은 없다
     */
    void restored(Team team, UUID actor, List<UUID> members);

    /** 모임은 되살아났지만 모임 수 한도로 돌아오지 못했다. 빠진 사람에게. */
    void restoreExcluded(Team team, List<UUID> excluded);

    /**
     * 모임이 곧 끝난다({@link Team#endsAt()}, {@link Team#endPolicy()}). 멤버 모두에게. 끝나는 날 작업이 부른다 — 끝나는 날을
     * 바꾸면 다시 간다.
     */
    void ending(Team team, List<UUID> members);

    /** 아무것도 하지 않는다. 알림이 필요 없는 조립·시험에 쓴다. */
    TeamEvents NONE = new TeamEvents() {
        @Override
        public void joinRequested(Team team, UUID ownerId, TeamJoinRequest request) {}

        @Override
        public void joinApproved(Team team, TeamJoinRequest request) {}

        @Override
        public void joinDeclined(Team team, TeamJoinRequest request) {}

        @Override
        public void memberJoined(Team team, UUID ownerId, TeamMember member) {}

        @Override
        public void memberRemoved(Team team, UUID memberId, Instant removedAt) {}

        @Override
        public void ownerChanged(Team team, UUID newOwnerId, Instant changedAt) {}

        @Override
        public void deleted(Team team, UUID actor, List<UUID> members) {}

        @Override
        public void restored(Team team, UUID actor, List<UUID> members) {}

        @Override
        public void restoreExcluded(Team team, List<UUID> excluded) {}

        @Override
        public void ending(Team team, List<UUID> members) {}
    };
}
