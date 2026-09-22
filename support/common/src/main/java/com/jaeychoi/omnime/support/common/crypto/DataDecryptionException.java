package com.jaeychoi.omnime.support.common.crypto;

/**
 * 암호문을 풀지 못했다.
 *
 * <p><b>왜 못 풀었는지를 가려 담는다.</b> 열쇠가 없는 것과 내용이 손상된 것은 전혀 다른 사고다 —
 * 앞은 배포·설정 실수라 열쇠를 넣으면 되돌아오고, 뒤는 그 행이 이미 망가진 것이라 되돌아오지 않는다.
 * 뭉뚱그리면 운영자가 어느 쪽인지 모른 채 밤을 샌다.
 *
 * <p>메시지에 <b>평문도 암호문도 담지 않는다.</b> 이 예외는 로그로 나가고, 로그는 이 값을 지키려고
 * 암호화한 바로 그 자리다.
 */
public class DataDecryptionException extends RuntimeException {

    private final Reason reason;

    public enum Reason {
        /** 봉투 모양이 아니다. 평문이 그대로 들어 있거나 다른 형식이다. */
        NOT_AN_ENVELOPE,
        /** 봉투 판(첫 바이트)을 모른다. 옛 앱이 새 형식을 만난 경우다. */
        UNKNOWN_FORMAT,
        /** 그 번호의 열쇠를 들고 있지 않다. <b>설정 문제이지 데이터 문제가 아니다.</b> */
        UNKNOWN_KEY,
        /** 열쇠는 맞는데 내용이 맞지 않는다. GCM 태그가 걸렀다 — 손상됐거나 바뀌었다. */
        TAMPERED
    }

    public DataDecryptionException(Reason reason) {
        this(reason, null);
    }

    public DataDecryptionException(Reason reason, Throwable cause) {
        super("failed to decrypt: " + reason, cause);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }

    /** 열쇠를 넣으면 되돌아오는 사고인지. 경보를 어느 등급으로 올릴지가 여기서 갈린다. */
    public boolean isConfigurationProblem() {
        return reason == Reason.UNKNOWN_KEY || reason == Reason.UNKNOWN_FORMAT;
    }
}
