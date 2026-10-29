package com.jaeychoi.omnime.domain.assistant.action;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;

/** 기다리는 일. 모든 조회·바꾸기는 주인으로 거른다 — 남의 id를 넣으면 없는 것과 같다. */
public interface PendingActionStore {

    void save(PendingAction action);

    Optional<PendingAction> find(UUID userId, UUID actionId);

    /** 이 요청들이 남긴 일 전부(상태를 가리지 않는다), 남긴 차례. 대화의 턴마다 카드를 그린다. */
    List<PendingAction> ofRequests(UUID userId, Collection<UUID> requestIds);

    /** 이 사람의 기다리는 일 중 {@code since} 뒤에 남긴 것, 오래된 차례. */
    List<PendingAction> pending(UUID userId, Instant since);

    /**
     * 기다리는 일을 다음 상태로 — 지금 {@code from}이고 {@code since} 뒤에 남긴 것일 때만. 두 기기에서 함께 눌러도 한쪽만 바뀐다.
     *
     * @return 바꿨으면 참
     */
    boolean move(
            UUID userId, UUID actionId, PendingAction.Status from, PendingAction.Status to, Instant since, Instant at);

    /**
     * 서버가 일을 닫는다 — 지금 {@code from}일 때만 {@link PendingAction.Status#DECLINED}로 옮기고 까닭을 함께 적는다.
     *
     * @return 닫았으면 참
     */
    boolean close(UUID userId, UUID actionId, PendingAction.Status from, PendingAction.Closure closure, Instant at);

    /** 이 요청들이 닫게 한 일(같은 대상의 새 카드에 밀린 앞 카드), 남긴 차례. */
    List<PendingAction> closedBy(UUID userId, Collection<UUID> requestIds);

    /**
     * 바로 한 일을 되돌린 것으로 적는다 — 바로 한 일이고({@link PendingAction#autoApplied()}) {@code DONE}이고 아직 되돌리지 않았을 때만.
     * 두 기기에서 함께 눌러도 한쪽만 이긴다.
     *
     * @return 적었으면 참
     */
    boolean markUndone(UUID userId, UUID actionId, Instant at);

    /** 되돌리기가 실패했다 — 되돌린 때를 지운다. */
    void clearUndone(UUID userId, UUID actionId);

    /** 실행을 마친 일의 다음 상태(끝났으면 {@code DONE}, 걸렸으면 다시 {@code PENDING})와 돌려줄 것. {@code RUNNING}인 것만 바꾼다. */
    void finish(UUID userId, UUID actionId, PendingAction.Status status, Optional<JsonNode> result, Instant at);
}
