package com.jaeychoi.omnime.support.common;

import java.time.Instant;

/**
 * 한도를 세는 한 구간. <b>시작과 끝을 함께 준다</b> — 둘을 따로 계산하면 앵커가 사람마다 달라지는 날
 * 한쪽만 고쳐 어긋난다. 어긋나면 사용자는 "초기화됐다고 했는데 여전히 막힘"을 만난다.
 *
 * <p>{@code resetsAt}은 <b>다음 구간이 시작하는 순간</b>이다. 이 구간의 마지막 순간이 아니라 다음
 * 구간의 첫 순간이라 경계에 빈틈이나 겹침이 없다.
 */
public record QuotaPeriod(Instant startsAt, Instant resetsAt) {}
