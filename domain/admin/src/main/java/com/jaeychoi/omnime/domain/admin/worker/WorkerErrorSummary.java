package com.jaeychoi.omnime.domain.admin.worker;

/**
 * 워커 표에 남는 실패 한 줄. <b>예외 클래스 이름과 고정된 짧은 글뿐이다.</b> 예외 메시지는 사용자 글·주소·id를 품을 수 있어 싣지 않는다 — 원인은 같은
 * 시각의 서버 로그가 든다.
 *
 * @param text 예: {@code DataAccessResourceFailureException: failed inside the run}
 */
public record WorkerErrorSummary(String text) {

    /** 칸 길이의 상한. 클래스 이름이 길어도 표가 부풀지 않게. */
    static final int MAX_LENGTH = 200;

    /** 예외가 회차 밖으로 나왔다. */
    public static WorkerErrorSummary thrown(Throwable failure) {
        return of(failure, "escaped the run");
    }

    /** 워커가 잡아 삼킨 실패. 회차는 이어 돌았다. */
    public static WorkerErrorSummary caught(Throwable failure) {
        return of(failure, "failed inside the run");
    }

    private static WorkerErrorSummary of(Throwable failure, String note) {
        String name = failure == null ? "UnknownFailure" : failure.getClass().getSimpleName();
        if (name.isEmpty()) {
            name = failure.getClass().getName();
        }
        String text = name + ": " + note;
        return new WorkerErrorSummary(text.length() > MAX_LENGTH ? text.substring(0, MAX_LENGTH) : text);
    }
}
