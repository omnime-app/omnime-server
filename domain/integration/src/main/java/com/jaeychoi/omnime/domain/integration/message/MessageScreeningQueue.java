package com.jaeychoi.omnime.domain.integration.message;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

/**
 * 선별을 기다리는 메시지의 대기열.
 *
 * <p>전달 보증은 <b>최대 한 번</b>이다 — 꺼낸 직후 워커가 죽으면 그 id는 사라진다. 그것으로 메시지를
 * 잃지 않는 이유는 메시지가 여전히 DB에 {@code PENDING}으로 남아 있고 스윕이 되찾기 때문이다.
 * 신뢰성 있는 큐를 Redis에 만들지 않는 이유가 이것이다.
 */
public interface MessageScreeningQueue extends MessageScreeningGateway {

    Optional<UUID> poll(Duration timeout);
}
