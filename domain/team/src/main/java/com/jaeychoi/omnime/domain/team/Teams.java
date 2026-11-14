package com.jaeychoi.omnime.domain.team;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import com.jaeychoi.omnime.domain.team.invite.TeamInvite;
import com.jaeychoi.omnime.domain.team.join.TeamJoinRequest;

/**
 * 모임 저장소. 모임·멤버·초대·가입 신청·못 들어오는 사람을 한 곳에서 다룬다 — 자리 세기와 넣기가 한 트랜잭션이어야 동시에
 * 들어오는 사람이 한도를 넘지 않는다.
 *
 * <p><b>잠금 순서는 사용자 → 모임 하나다.</b> 내 모임 수를 세고 늘리는 일은 사용자 잠금이, 멤버 수·상태·모임장·초대를 바꾸는 일은
 * 모임 잠금이 줄 세운다. 둘 다 필요하면 늘 사용자를 먼저(그것도 id 차례로) 잠근다. 이 순서 하나만 지키면 서로 기다리다 멈추는
 * 일이 없다.
 */
public interface Teams {

    /** 잠그지 않고 읽는다. 모임이 없으면 비어 있다. */
    Optional<TeamState> read(UUID teamId);

    Optional<TeamInvite> findInviteByTokenHash(byte[] tokenHash);

    Optional<TeamInvite> findInviteByCodeDigest(byte[] codeDigest);

    Optional<TeamJoinRequest> findRequest(UUID requestId);

    /** 이 사람이 모임장·멤버인 모임 전부(삭제 대기 포함, 상태 무관), 들어온 차례. 잠그지 않는다. */
    List<TeamState> teamsOf(UUID userId);

    /** 이 사람이 남긴 기다리는 가입 신청, 신청한 차례. */
    List<TeamJoinRequest> pendingRequestsBy(UUID userId);

    /** 이 모임들의 모습(모임·모임장·멤버 수). 모임 수와 상관없이 한 번에 읽고, 없는 모임은 빠진다. 잠그지 않는다. */
    List<TeamOverview> overviewsOf(Collection<UUID> teamIds);

    /**
     * 운영자가 숨긴(지우지 않은) 모임 중 이 사람이 모임장인 것, 들어온 차례. 탈퇴 막기만 쓴다 — 숨긴 모임의 모임장이 탈퇴하면 모임장 없는 모임이
     * 남는다(설계 6절).
     */
    List<TeamOverview> hiddenOwnedBy(UUID userId);

    /** 이 사람의 모임 수({@link TeamState#teamCountOf}). 잠그지 않고 센다 — 보여 주기만 하고 막는 데 쓰지 않는다. */
    int teamCountOf(UUID userId);

    /**
     * 곧 끝남을 알릴 진행 중인 모임 — 끝나는 날이 {@code now}보다 뒤이고 {@code now + lead} 안이며, 그 끝나는 날로는 아직 알리지
     * 않았다({@link LockedTeam#markEndingNoticed}). 끝나는 날 차례로 {@code limit}개까지. 잠그지 않는다.
     */
    List<UUID> endingNoticeDue(Instant now, Duration lead, int limit);

    /** 끝나는 날이 되었거나 지난 진행 중인 모임, 끝나는 날 차례로 {@code limit}개까지. 잠그지 않는다. */
    List<UUID> endDue(Instant now, int limit);

    /**
     * 완전 삭제할 시각(삭제 요청 + {@link Team#RESTORE_WINDOW})이 되었거나 지난, 지우지 않은 삭제 대기 모임, 그 시각 차례로 {@code limit}개까지.
     * <b>운영자가 숨긴 모임도 든다</b> — 숨김과 상관없이 정리한다(설계 8절). 잠그지 않는다.
     */
    List<UUID> purgeDue(Instant now, int limit);

    /** 이 사용자를 잠그고 한 트랜잭션에서 일한다. 모임을 만들 때 쓴다. */
    <T> T lockedUser(UUID userId, Function<LockedUser, T> work);

    /**
     * {@code userIds}를 id 차례로 잠그고, 그다음 모임 행을 잠근 뒤 한 트랜잭션에서 일한다. 잠근 뒤에 모임을 다시 읽는다. 모임이
     * 없으면 빈 값이다.
     *
     * <p>{@link LockedTeam#teamCountOf}는 여기서 잠근 사람에게만 부른다.
     */
    <T> Optional<T> locked(UUID teamId, Collection<UUID> userIds, Function<LockedTeam, T> work);

    /**
     * 정기 작업용. {@link #locked}과 같되 사용자는 잠그지 않고, <b>남이 모임 행을 잡고 있으면 기다리지 않고 빈 값을 준다</b>({@code FOR
     * UPDATE SKIP LOCKED}). 여러 대가 같은 모임을 함께 집어도 한 대만 일하고 나머지는 지나간다 — 다음 회차가 다시 본다. 잡은 뒤에 모임을
     * 다시 읽으므로 그사이 남이 바꾼 상태를 본다.
     */
    <T> Optional<T> lockedIfFree(UUID teamId, Function<LockedTeam, T> work);

    /**
     * {@link #lockedIfFree}와 같되 운영자가 숨긴 모임도 잠근다(지운 모임은 아니다). 완전 삭제 정리만 쓴다 — 보이는 모임 조건의 유일한
     * 예외다(설계 7절).
     */
    <T> Optional<T> lockedIfFreeEvenIfHidden(UUID teamId, Function<LockedTeam, T> work);
}
