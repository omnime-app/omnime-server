package com.jaeychoi.omnime.domain.integration.poll;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * 읽어 왔지만 아직 선별 대기열에 싣지 않은 글. 넣는 것은 {@link PolledRoomRepository#recordPoll}이 지문과
 * 한 트랜잭션으로 한다.
 *
 * <p><b>실은 글은 곧바로 지운다.</b> 선별을 거치지 않은 남의 글이라 오래 둘 이유가 없다 — 수신 경로는
 * 원래 걸러 낼 메시지를 한 번도 저장하지 않는데, 이 상자는 제공자를 다시 부르지 않으려고 그 원칙에서
 * 잠깐 비켜선 자리다. 그래서 본문은 잠가 두고 머무는 시간은 다음 싣기(1분)까지다.
 */
public interface PolledMessageOutbox {

    /** 오래 기다린 것부터. */
    List<PolledMessage> pending(int limit);

    void delete(Collection<UUID> ids);
}
