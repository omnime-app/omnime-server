package com.jaeychoi.omnime.domain.roster.solve;

/** 풀이기를 쓸 수 없다 — 네이티브 라이브러리를 불러오지 못했다. 계산 한 번을 실패로 닫는다. */
public class SolverUnavailableException extends RuntimeException {

    public SolverUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
