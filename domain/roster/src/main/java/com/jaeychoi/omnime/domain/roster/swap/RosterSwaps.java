package com.jaeychoi.omnime.domain.roster.swap;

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

    /** 근무표의 게시된 revision에서 근무 바꾸기로 바뀐 칸과 그 요청. */
    Map<CellKey, UUID> swappedCells(UUID rosterId);
}
