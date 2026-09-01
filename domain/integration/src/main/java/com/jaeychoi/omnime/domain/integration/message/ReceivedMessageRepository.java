package com.jaeychoi.omnime.domain.integration.message;

import java.util.Optional;
import java.util.UUID;

/** 관문을 통과해 받아 둔 메시지. 연동 행에 딸려 있고 연동이 지워지면 함께 사라진다. */
public interface ReceivedMessageRepository {

    /**
     * 이미 있으면 아무것도 하지 않고 빈 값을 돌려준다. 제공자의 재전송과 동시 요청을 모두 여기서
     * 막으므로, 판정은 애플리케이션 검사가 아니라 {@code (connection_id, external_message_id)}
     * 유니크 제약이 한다.
     *
     * <p>저장이 관문 뒤로 옮겨 가면서 이 자리가 중복을 막는 <b>유일한</b> 지점이 됐다. 수신 시점의
     * 값싼 사전 검사는 없앴다 — 저장되는 것은 통과한 메시지뿐이고, 걸린 메시지는 두 번 와도 두 번 다
     * 버려지므로 막을 것이 없다.
     */
    Optional<ReceivedMessage> saveIfAbsent(ReceivedMessage message);

    /** 받아 둔 메시지 하나. 확정된 일정이 어느 대화의 어느 메시지에서 나왔는지 되짚을 때 쓴다. */
    Optional<ReceivedMessage> findById(UUID id);
}
