package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * "그거·방금 만든 일정"이 가리킬 수 있는 <b>최근에 손댄 일정</b>. 가장 최근 것부터 준다.
 *
 * <p>이름도 날짜도 없는 말이라 조건으로 찾을 것이 없다. 대신 사용자가 방금 한 일이 단서다 — AI 제안으로 만들거나 바꾼
 * 일정이 가장 굳고, 그다음이 손으로 만들거나 고친 일정이다. 다른 일정의 제목을 모델에게 보내 고르게 하지 않는다(개인정보).
 *
 * <p>일정과 해석 기록을 함께 봐야 해서 두 모듈 밖에 구현이 있다. 지운 일정·가져온 일정은 주지 않는다.
 */
public interface RecentScheduleLookup {

    /** 최근 기록을 보지 않는 구현. 시험의 기본값이다. */
    RecentScheduleLookup NONE = new RecentScheduleLookup() {
        @Override
        public List<UUID> appliedByAiSince(UUID userId, InterpretationOrigin origin, OffsetDateTime since) {
            return List.of();
        }

        @Override
        public List<UUID> changedSince(UUID userId, OffsetDateTime since) {
            return List.of();
        }
    };

    /**
     * {@code since} 뒤에 이 사용자의 <b>AI 제안이 만들거나 바꾼</b> 일정. 요청이 메신저의 한 방에서 왔으면 그 방에서 온
     * 일정만이다 — 다른 방의 대화가 만든 일정을 "그거"로 짚지 않는다.
     */
    List<UUID> appliedByAiSince(UUID userId, InterpretationOrigin origin, OffsetDateTime since);

    /** {@code since} 뒤에 만들거나 고친 이 사용자의 일정. 누가 고쳤는지는 가리지 않는다. */
    List<UUID> changedSince(UUID userId, OffsetDateTime since);
}
