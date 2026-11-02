package com.jaeychoi.omnime.domain.admin.snapshot;

import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 지난 24시간의 추세 — 15분 칸마다 값 이름별 <b>최댓값</b>(그 15분 안의 가장 높은 대기·가장 오래 기다린 초). 칸 끝값이 아니라 최댓값인 까닭은, 30초
 * 동안 솟았다 빠진 밀림도 상태판에서 보이게 하려는 것이다.
 */
public record OpsTrend(Instant from, Instant to, Duration bucket, List<TrendBucket> buckets) {

    public OpsTrend {
        buckets = List.copyOf(buckets);
    }

    /** 이름이 {@code Bucket}이면 OpenAPI 문서에서 같은 이름의 다른 스키마(모임 퍼널)와 겹쳐 모양이 잘못 실린다. */
    public record TrendBucket(Instant start, Map<String, Long> peaks) {

        public TrendBucket {
            peaks = Collections.unmodifiableMap(new TreeMap<>(peaks));
        }
    }
}
