package com.jaeychoi.omnime.domain.integration.poll;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.message.MessageScreeningGateway;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 보낼 상자의 글을 선별 대기열에 싣는다. 그 뒤는 Slack·Webex·Discord와 한 길이다(판정·저장·해석).
 *
 * <p>싣고 나서 지우기 전에 죽으면 다음 회차가 같은 글을 다시 싣는다. 수신 저장의
 * {@code (connection_id, external_message_id)} 유니크가 두 번째를 튕기므로 결과는 같다. 반대로 지우고 나서
 * 싣는 순서면 그 사이에 죽었을 때 글이 사라진다.
 */
@Slf4j
@RequiredArgsConstructor
public class DispatchPolledMessages {

    private final PolledMessageOutbox outbox;
    private final MessageScreeningGateway screening;
    private final int batchSize;

    /** 실은 글 수. 대기열이 받지 않으면 거기서 멈추고 남은 것은 다음 회차가 싣는다. */
    public int dispatch() {
        List<UUID> sent = new ArrayList<>();
        try {
            for (PolledMessage message : outbox.pending(batchSize)) {
                screening.submit(message.toCandidate());
                sent.add(message.id());
            }
        } catch (RuntimeException notQueued) {
            log.warn("polled message dispatch stopped, screening queue did not take it: {}", notQueued.toString());
        }
        if (!sent.isEmpty()) {
            outbox.delete(sent);
        }
        return sent.size();
    }
}
