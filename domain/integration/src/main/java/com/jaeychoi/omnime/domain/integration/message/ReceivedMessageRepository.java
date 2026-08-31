package com.jaeychoi.omnime.domain.integration.message;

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
}
