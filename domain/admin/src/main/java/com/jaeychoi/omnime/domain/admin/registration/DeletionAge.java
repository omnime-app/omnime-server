package com.jaeychoi.omnime.domain.admin.registration;

import java.util.List;

/** 만든 지 얼마 만에 지웠나의 한 칸. 칸 경계는 아래 끝을 넣고 위 끝을 뺀다(한 시간 정각은 {@code 1h_1d}). */
public record DeletionAge(String bucket, long total, long omni) {

    /** 칸 이름, 짧은 것부터: 한 시간 안 · 하루 안 · 일주일 안 · 30일 안 · 그 뒤. */
    public static final List<String> BUCKETS = List.of("under_1h", "1h_1d", "1d_7d", "7d_30d", "over_30d");
}
