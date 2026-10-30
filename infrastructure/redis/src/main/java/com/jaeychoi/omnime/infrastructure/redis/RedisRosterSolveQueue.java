package com.jaeychoi.omnime.infrastructure.redis;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.redis.core.StringRedisTemplate;

import com.jaeychoi.omnime.domain.roster.solve.RosterSolveQueue;

import lombok.extern.slf4j.Slf4j;

/**
 * 근무표 계산 대기열 — {@code LPUSH}/{@code BRPOP}, 리스트 하나에 계산 id만 싣는다({@link RedisInterpretationJobQueue}와 같은 꼴, 열쇠는
 * 따로). 전달은 최대 한 번이다 — 꺼낸 직후 워커가 죽어도 계산은 DB에 RUNNING으로 남고 임차가 지나면 스윕이 되살린다.
 */
@Slf4j
final class RedisRosterSolveQueue implements RosterSolveQueue {

    private static final String KEY = "omnime:roster:solve-runs";

    private final StringRedisTemplate redis;

    RedisRosterSolveQueue(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public void enqueue(UUID runId) {
        redis.opsForList().leftPush(KEY, runId.toString());
    }

    @Override
    public Optional<UUID> poll(Duration timeout) {
        String runId = redis.opsForList().rightPop(KEY, timeout);
        if (runId == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(runId));
        } catch (IllegalArgumentException malformed) {
            log.warn("roster solve queue held a value that is not a run id");
            return Optional.empty();
        }
    }
}
