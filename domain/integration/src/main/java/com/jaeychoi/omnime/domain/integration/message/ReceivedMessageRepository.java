package com.jaeychoi.omnime.domain.integration.message;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** 받아 둔 메시지. 연동 행에 딸려 있고 연동이 지워지면 함께 사라진다. */
public interface ReceivedMessageRepository {

    /**
     * 본문을 가져오기 전에 값싸게 걸러 내는 검사다. 이것만으로 멱등성이 서지는 않는다 — 같은 이벤트가
     * 동시에 두 번 들어오면 둘 다 통과한다. 보증은 {@link #saveIfAbsent}가 한다.
     */
    boolean existsByConnectionIdAndExternalMessageId(UUID connectionId, String externalMessageId);

    /**
     * 이미 있으면 아무것도 하지 않고 빈 값을 돌려준다. 제공자의 재전송과 동시 요청을 모두 여기서
     * 막으므로, 판정은 애플리케이션 검사가 아니라 {@code (connection_id, external_message_id)}
     * 유니크 제약이 한다.
     */
    Optional<ReceivedMessage> saveIfAbsent(ReceivedMessage message);

    /** 받아 둔 메시지 하나. 확정된 일정이 어느 대화의 어느 메시지에서 나왔는지 되짚을 때 쓴다. */
    Optional<ReceivedMessage> findById(UUID id);

    /**
     * 아직 선별하지 않은 채 오래 남아 있는 메시지. 큐에 싣지 못했거나 워커가 꺼낸 뒤 죽은 것들이고,
     * 복구 스윕이 이 질의로 되찾는다.
     */
    List<UUID> findPendingScreeningBefore(Instant threshold, int limit);

    /** 일정 얘기로 보고 해석으로 넘겼다. */
    void markAccepted(UUID id, Float relevanceScore);

    /** 일정 얘기가 아니어서 걸렀다. <b>본문을 지운다</b> — 남기는 것은 걸렀다는 사실과 점수뿐이다. */
    void markRejected(UUID id, Float relevanceScore);
}
