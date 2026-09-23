package com.jaeychoi.omnime.domain.admin.usage;

/**
 * 입력 출처 하나의 제출 실패율. {@code failureRate = failed / submitted}(이벤트 수)이고 제출이 0이면 0이다.
 *
 * <p>분모에 실패를 더하지 않는 이유는 앱이 {@code import_submitted}를 <b>보내기 전에</b> 남기기 때문이다 —
 * 실패한 제출도 이미 제출로 한 번 세어져 있어, 더하면 같은 시도를 두 번 센다.
 */
public record SourceFailureRate(String source, long submitted, long failed, double failureRate) {

    public static SourceFailureRate of(String source, long submitted, long failed) {
        return new SourceFailureRate(source, submitted, failed, submitted == 0 ? 0d : (double) failed / submitted);
    }
}
