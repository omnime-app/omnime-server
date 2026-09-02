package com.jaeychoi.omnime.domain.admin.metrics;

/**
 * 입력 출처 하나의 결과 분포. {@code noSchedule}은 실패가 아니다 — 잡담 메시지에 일정이 없는 것은
 * 정상이고, 메신저를 물리면 이쪽이 대다수다. 실패와 섞어 세면 성공률이 근거 없이 낮아 보인다.
 */
public record SourceOutcome(String inputSource, long done, long noSchedule, long failed, long running) {

    public long total() {
        return done + noSchedule + failed + running;
    }
}
