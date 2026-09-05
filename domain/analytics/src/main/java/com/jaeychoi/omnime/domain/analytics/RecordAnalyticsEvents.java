package com.jaeychoi.omnime.domain.analytics;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 보내온 이벤트 배치를 받아 적는다.
 *
 * <p><b>이 유스케이스는 거절하지 않는다.</b> 클라이언트의 버퍼는 전송이 실패하면 같은 배치를 큐 앞에
 * 되돌려 놓고 다시 보낸다 — 성공할 때까지, 실패 이유를 가리지 않고. 그래서 서버가 배치 하나를 400으로
 * 물리면 그 배치는 영원히 다시 온다. 계측을 위해 만든 길이 제품을 두드리는 길이 되는 것이다.
 *
 * <p>그래서 쓸 수 없는 이벤트는 <b>그 한 건만 조용히 빼고</b> 나머지를 받아 202로 답한다. 무엇이
 * 빠졌는지는 돌려주는 저장 건수와 보낸 건수의 차이로 드러난다.
 *
 * <p>이름은 미리 정해 둔 목록으로 거르지 않는다. 이벤트가 하나 늘 때마다 서버를 배포해야 한다면
 * 계측은 늘지 않는다. 모르는 이름은 모르는 이름 그대로 쌓이고, 읽는 쪽이 이름 그대로 그린다.
 */
@RequiredArgsConstructor
public class RecordAnalyticsEvents {

    private final AnalyticsEventRepository events;
    private final Clock clock;

    /** @return 새로 저장된 건수. 중복과 버려진 것은 세지 않는다. */
    public int record(UUID userId, List<AnalyticsEventDraft> drafts) {
        if (drafts == null || drafts.isEmpty()) {
            return 0;
        }
        Instant now = clock.instant();
        List<AnalyticsEvent> usable = drafts.stream()
                .filter(RecordAnalyticsEvents::isUsable)
                .map(draft -> AnalyticsEvent.received(
                        draft.clientEventId(),
                        userId,
                        draft.name(),
                        draft.occurredAt(),
                        draft.anonymousId(),
                        draft.sessionId(),
                        draft.props(),
                        draft.client(),
                        now))
                .toList();
        return usable.isEmpty() ? 0 : events.saveNew(usable);
    }

    /**
     * 셋이 없으면 그 행은 아무 질문에도 답하지 못한다 — 무엇이(name), 언제(occurredAt), 그리고 같은
     * 것을 두 번 세지 않기 위한 기준(clientEventId). 나머지는 없어도 세는 데 지장이 없으므로 받는다.
     */
    private static boolean isUsable(AnalyticsEventDraft draft) {
        return draft != null
                && draft.clientEventId() != null
                && draft.occurredAt() != null
                && draft.name() != null
                && !draft.name().isBlank();
    }
}
