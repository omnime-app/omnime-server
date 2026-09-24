package com.jaeychoi.omnime.app.api.config;

/**
 * 의미 벡터 채우기. 워커 패키지가 {@link ScheduleMatchIndexer}(이 패키지 안에 닫힌 구현)를 직접 알지 않게 여는 한 줄짜리
 * 자리다.
 */
@FunctionalInterface
public interface ScheduleMatchBackfill {

    /** 벡터가 없는 일정을 {@code batchSize}건씩 최대 {@code maxBatches}번 채우고 채운 수를 돌려준다. */
    int fillMissing(int batchSize, int maxBatches);
}
