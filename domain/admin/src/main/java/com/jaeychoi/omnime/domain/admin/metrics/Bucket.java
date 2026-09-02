package com.jaeychoi.omnime.domain.admin.metrics;

/**
 * 히스토그램 한 칸. {@code lowerBound} 이상 다음 칸 미만을 센다.
 *
 * <p>칸 나누기를 서버가 하는 이유는 화면마다 다르게 나누면 같은 분포가 다른 모양으로 보이기
 * 때문이다. 임계값을 이 위에 그어야 하므로 칸이 흔들리면 안 된다.
 */
public record Bucket(double lowerBound, long count) {}
