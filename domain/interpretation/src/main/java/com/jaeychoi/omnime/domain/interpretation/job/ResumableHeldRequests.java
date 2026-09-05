package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Instant;
import java.util.UUID;

/**
 * 붙잡아 둔 요청이 있고, 지금 그것을 풀 자리도 있는 사용자 하나.
 *
 * <p>{@code periodStartsAt}을 함께 드는 이유는 알림을 <b>한도 구간마다 한 번</b>만 보내기 위해서다.
 * 이 값이 발송 원장의 키가 되므로, 구간이 넘어가기 전에는 몇 번을 훑어도 두 번째 알림이 나가지 않고
 * 구간이 넘어가면 새 키가 되어 다시 한 번 나간다. 사람마다 구간이 다를 수 있다는 것도 그대로 담긴다.
 */
public record ResumableHeldRequests(UUID userId, Instant periodStartsAt, long heldCount) {}
