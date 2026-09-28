package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Instant;
import java.util.UUID;

/**
 * 받아 둔 메시지가 <b>어느 연동의 어느 방</b>에서 왔는지.
 *
 * <p>둘을 한 번에 되짚는 이유는 <b>같은 행에서 나오기 때문이다</b> — 메시지 행이 연동 id와 방 id를
 * 함께 든다. 따로 물으면 같은 행을 두 번 읽는다.
 *
 * <p>쓰는 자리는 다르다. <b>방은 대상 판정을 좁히는 가산점</b>이고, <b>연동은 자동화 설정을 고르는
 * 키</b>다 — 사용자가 워크스페이스마다 다른 반영 방식을 걸 수 있어야 하고, 그 판정이 이 값에 달려 있다.
 *
 * <p>둘 다 없을 수 있다. 앱 안 입력과 공유하기에는 가리킬 메시지가 없고, 연동이 끊기면 메시지도 함께
 * 지워진다. 그때는 방을 모르는 채로 대상을 찾고, 자동화는 제공자 단위 설정으로 떨어진다.
 *
 * <p>{@code occurredAt}은 <b>메시지가 방에 올라온 시각</b>(제공자가 알려 준 것)이다. 메시지 속 "내일"은 이 시각을 기준으로
 * 푼다 — 큐가 밀리거나 다시 시도해 해석이 늦게 돌아도 날짜가 밀리지 않는다.
 */
public record InterpretationMessageOrigin(UUID connectionId, String room, Instant occurredAt) {}
