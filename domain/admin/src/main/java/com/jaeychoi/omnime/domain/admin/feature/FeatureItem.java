package com.jaeychoi.omnime.domain.admin.feature;

/**
 * 기능 묶음 안의 항목 하나. {@code label}은 앱 이벤트 이름이거나({@code source = event}) 서버 기록 항목의 이름이다
 * ({@code source = server}, {@link ServerFeature}). {@code count}는 건수, {@code users}는 그 건을 만든 사람 수다.
 */
public record FeatureItem(String label, String source, long count, long users) {

    public static final String EVENT = "event";
    public static final String SERVER = "server";
}
