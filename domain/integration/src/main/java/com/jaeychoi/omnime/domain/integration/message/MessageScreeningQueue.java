package com.jaeychoi.omnime.domain.integration.message;

import java.time.Duration;
import java.util.Optional;

/**
 * 선별을 기다리는 메시지의 대기열.
 *
 * <p>전달 보증은 <b>최대 한 번</b>이고, 이 큐가 유일한 보관처다 — 아직 저장되지 않은 메시지를
 * 나르므로 꺼낸 직후 워커가 죽으면 그 메시지는 되찾을 곳이 없다.
 *
 * <p><b>그 유실을 감수한다.</b> 큐는 Redis이고 AOF({@code appendonly yes} / {@code appendfsync
 * everysec})라 정상 재시작은 견디고 최악이 1초치다. 메신저 메시지는 100% 해석해야 하는 것이 아니라서
 * 그만큼은 받아들이고, 대신 남의 대화가 DB에 한 번도 닿지 않는 것을 얻는다.
 *
 * <p>해석 대기열과 키를 나누는 이유는 두 워커가 서로의 일을 꺼내면 안 되기 때문이다.
 */
public interface MessageScreeningQueue extends MessageScreeningGateway {

    Optional<ScreeningCandidate> poll(Duration timeout);
}
