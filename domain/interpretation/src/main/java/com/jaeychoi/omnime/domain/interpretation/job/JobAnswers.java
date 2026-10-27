package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * 요청마다 에이전트가 한 말 답. AI 대화가 제안 카드 위에 말풍선으로 그린다. 본문은 잠가서 둔다(일정 내용을 말한다).
 *
 * <p>사건(SSE)에는 싣지 않는다 — 앱은 끝났다는 알림을 받고 자기 권한으로 대화를 다시 읽는다.
 */
public interface JobAnswers {
    void save(UUID jobId, String answer);

    /** 그 사람의 요청들 중 답이 있는 것만. */
    Map<UUID, String> answersOf(UUID userId, Collection<UUID> jobIds);

    JobAnswers NONE = new JobAnswers() {
        @Override
        public void save(UUID jobId, String answer) {}

        @Override
        public Map<UUID, String> answersOf(UUID userId, Collection<UUID> jobIds) {
            return Map.of();
        }
    };
}
