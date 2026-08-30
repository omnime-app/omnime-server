package com.jaeychoi.omnime.infrastructure.redis;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.redis.core.StringRedisTemplate;

import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobQueue;

import lombok.extern.slf4j.Slf4j;

/**
 * {@code LPUSH} / {@code BRPOP}으로 만든 대기열. 리스트 하나에 <b>잡 id만</b> 싣는다 — 입력 본문은
 * DB에 있고, 큐가 통째로 사라져도 복구 스윕이 status를 보고 다시 채운다.
 *
 * <p>{@code BRPOP}은 값이 들어올 때까지 커넥션 하나를 붙잡는다. 폴링 간격만큼 늦게 시작하는 일이
 * 없어야 앱이 해석을 기다리는 시간이 짧아진다.
 *
 * <p>전달 보증은 <b>최대 한 번</b>이다 — 꺼낸 직후 워커가 죽으면 그 id는 사라진다. 그것으로 잡을
 * 잃지 않는 이유는 잡이 여전히 DB에 {@code RUNNING}으로 남아 있고 스윕이 되돌리기 때문이다.
 * Redis에 신뢰성 있는 큐(RPOPLPUSH + 처리 중 리스트)를 만들지 않는 이유가 이것이다.
 */
@Slf4j
final class RedisInterpretationJobQueue implements InterpretationJobQueue {

    private static final String KEY = "omnime:interpretation:jobs";

    private final StringRedisTemplate redis;

    RedisInterpretationJobQueue(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public void enqueue(UUID jobId) {
        redis.opsForList().leftPush(KEY, jobId.toString());
    }

    @Override
    public Optional<UUID> poll(Duration timeout) {
        String jobId = redis.opsForList().rightPop(KEY, timeout);
        if (jobId == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(jobId));
        } catch (IllegalArgumentException malformed) {
            // 우리가 넣은 값이 아니다. 워커를 세우지 않고 그 하나만 버린다.
            log.warn("interpretation queue held a value that is not a job id");
            return Optional.empty();
        }
    }
}
