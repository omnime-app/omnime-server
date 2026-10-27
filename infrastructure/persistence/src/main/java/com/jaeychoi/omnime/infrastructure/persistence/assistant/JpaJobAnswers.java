package com.jaeychoi.omnime.infrastructure.persistence.assistant;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.interpretation.job.JobAnswers;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/** 요청마다 에이전트의 말 답. 주인은 작업 행에서 읽어 적는다 — 부르는 쪽이 넘긴 값을 믿지 않는다. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaJobAnswers implements JobAnswers {

    private final InterpretationJobAnswerJpaRepository answers;
    private final JdbcTemplate jdbc;

    @Override
    @Transactional
    public void save(UUID jobId, String answer) {
        UUID owner = jdbc.queryForObject("SELECT user_id FROM interpretation_jobs WHERE id = ?", UUID.class, jobId);
        answers.save(new InterpretationJobAnswerEntity(jobId, owner, answer));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, String> answersOf(UUID userId, Collection<UUID> jobIds) {
        if (jobIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, String> found = new LinkedHashMap<>();
        answers.findByUserIdAndJobIdIn(userId, jobIds).forEach(row -> found.put(row.jobId(), row.answer()));
        return found;
    }
}
