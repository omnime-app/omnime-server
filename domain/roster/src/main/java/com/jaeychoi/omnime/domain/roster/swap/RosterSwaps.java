package com.jaeychoi.omnime.domain.roster.swap;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.CellKey;

/**
 * 근무 바꾸기 요청 저장소. 쓰기는 근무표 잠금({@code Rosters#locked}) 안에서 부른다 — 상태·칸을 잠근 근무표로 본 뒤에 쓴다.
 *
 * <p><b>지우지 않는다</b>(W3) — 닫힌 요청도 근무표와 함께 남는다. 근무표 전체 보기의 "바뀐 칸" 설명이 여기서 온다. 하고 싶은 말은 사용자가 쓴
 * 글이라 잠가 둔다.
 *
 * <p><b>한 근무에 열린 요청 하나</b>(W4) — 열린 요청(PENDING_*)에 걸린 칸은 DB의 부분 고유 색인이 한 번 더 막는다.
 */
public interface RosterSwaps {

    void insert(RosterSwap swap);

    Optional<RosterSwap> find(UUID swapId);

    /** 근무표의 요청, 최근 것부터. {@code statuses}가 비면 전부. */
    List<RosterSwap> listByRoster(UUID rosterId, Set<SwapStatus> statuses);

    /** 근무표의 열린 요청(PENDING_*). */
    default List<RosterSwap> open(UUID rosterId) {
        return listByRoster(rosterId, Set.of(SwapStatus.PENDING_ACCEPT, SwapStatus.PENDING_APPROVAL));
    }

    /** 근무표마다 모임장의 승인을 기다리는 요청 수 — 모임장 카드의 "승인할 근무 바꾸기 N". 없는 근무표는 결과에 없다. */
    Map<UUID, Integer> pendingApprovals(Collection<UUID> rosterIds);

    /**
     * 상태가 {@code expected}일 때만 {@code next}로 바꾼다(조건부 쓰기) — 두 번 수락·늦은 승인이 이기지 못한다. 열린 상태를 떠나면 걸린 칸의
     * "열린 요청" 표시도 함께 내린다.
     *
     * @return 바꿨으면 참 — 그사이 상태가 바뀌었으면 거짓
     */
    boolean replace(RosterSwap next, SwapStatus expected);

    /**
     * 대신할 사람 찾기를 {@code takerId}가 맡는다 — 요청이 아직 PENDING_ACCEPT이고 맡은 사람이 없을 때만 상대를 채운다(조건부 쓰기). 동시에 눌러도
     * 한 사람만 이긴다. 상태는 그대로이고 뒤따르는 {@link #replace}가 바꾼다.
     *
     * @return 맡았으면 참 — 그사이 누가 맡았거나 닫혔으면 거짓
     */
    boolean take(UUID swapId, UUID takerId, Instant at);

    /** 대신할 사람 찾기의 물은 사람을 적는다 — 요청을 넣은 같은 트랜잭션에서. */
    void invite(UUID swapId, Collection<UUID> userIds);

    /** 요청마다 물은 사람들. 대신할 사람 찾기가 아닌 요청은 결과에 없다. */
    Map<UUID, List<SwapInvitee>> invitees(Collection<UUID> swapIds);

    default List<SwapInvitee> invitees(UUID swapId) {
        return invitees(List.of(swapId)).getOrDefault(swapId, List.of());
    }

    /**
     * 물은 사람이 "어려워요"라고 답했다 — 아직 답하지 않았을 때만(조건부 쓰기).
     *
     * @return 적었으면 참 — 물은 사람이 아니거나 이미 답했으면 거짓
     */
    boolean decline(UUID swapId, UUID userId, Instant at);

    /**
     * 요청한 사람이 모임장에게 알렸다고 적는다 — 아무도 맡지 않고 닫힌(DECLINED·EXPIRED) 대신할 사람 찾기에서, 아직 알리지 않았을 때만(조건부
     * 쓰기). 한 요청에 한 번이다.
     *
     * @return 적었으면 참
     */
    boolean alertOwner(UUID swapId, Instant at);

    /** 근무표의 게시된 revision에서 근무 바꾸기로 바뀐 칸과 그 요청. */
    Map<CellKey, UUID> swappedCells(UUID rosterId);

    /**
     * 마감({@code deadline})이 {@code now} 이전인 열린 요청(PENDING_*)이 있는 근무표, id 차례로 {@code after} 다음부터 {@code limit}개 — 마감
     * 정기 작업이 훑는다. 지운 근무표는 없다. 잠근 뒤 다시 본다.
     */
    List<UUID> rostersWithExpiredSwaps(Instant now, UUID after, int limit);

    /**
     * 물을 사람이 0명인 근무에서 요청한 사람이 모임장에게 알렸다고 적는다 — 그 사람·그 근무에 아직 적지 않았을 때만(한 번). 근무표 잠금 안에서 부른다.
     *
     * @param cell 요청한 사람의 근무(사람·날·근무)
     * @return 적었으면 참 — 이미 알렸으면 거짓
     */
    boolean markOwnerAlerted(UUID rosterId, CellKey cell, Instant at);

    /** 그 근무에서 모임장에게 알린 때. 알리지 않았으면 비어 있다. */
    Optional<Instant> ownerAlertedAt(UUID rosterId, CellKey cell);
}
