package com.jaeychoi.omnime.domain.interpretation.proposal;

/**
 * 이 제안을 만들어 낸 것들 — 어느 지시문이, 어느 모델에게 물었고, 모델이 뭐라고 답했는지.
 *
 * <p><b>있는 이유는 진단이다.</b> "오늘부터 오후 4시 스터디 매주"가 {@code NO_SCHEDULE}로 끝났을 때
 * 잡은 1회 시도에 오류 없이 깨끗했고, 모델이 무엇을 돌려줬는지는 어디에도 남아 있지 않았다. 원인을
 * 증거가 아니라 추론으로 좁혀야 했다. {@code NO_SCHEDULE}은 일부러 재시도하지 않으므로 이 기록이
 * 없으면 잘못 읽힌 해석은 영원히 보이지 않는다.
 *
 * <p><b>담는 것은 모델의 답뿐이다.</b> 지시문 원문도, 이미지 주소도, 자격 증명도 넣지 않는다. 답은
 * 사용자가 스스로 넣은 입력에서 나온 것이라 이미 저장하고 있는 {@code originalMessage}와 민감도가
 * 같다. 로그에는 남기지 않는다 — 남길 곳은 이 행 하나다.
 *
 * <p>세 값 모두 {@code null}일 수 있다. 지시문에 이름을 붙이기 전에, 그리고 이 기록을 남기기 전에
 * 저장된 제안이 이미 쌓여 있다.
 */
public record InterpretationTrace(String promptVersion, String model, String rawResponse) {

    /**
     * 저장하는 응답 원문의 상한. 정상 응답은 {@code max_tokens}가 512라 2천 자 언저리이므로 이 상한에
     * 닿는 것은 모델이 폭주했다는 뜻이고, 그때 필요한 것은 전문이 아니라 "무엇이 오기 시작했는지"다.
     * 상한이 없으면 진단용 컬럼 하나가 테이블에서 가장 큰 컬럼이 된다.
     */
    static final int MAX_RAW_RESPONSE_LENGTH = 4000;

    private static final String TRUNCATION_MARKER = "…[truncated]";

    public InterpretationTrace {
        rawResponse = bounded(rawResponse);
    }

    /** 아직 아무것도 모르는 기록. 저장 경로가 없던 시절의 행을 읽을 때 쓴다. */
    public static InterpretationTrace unknown() {
        return new InterpretationTrace(null, null, null);
    }

    private static String bounded(String rawResponse) {
        if (rawResponse == null || rawResponse.length() <= MAX_RAW_RESPONSE_LENGTH) {
            return rawResponse;
        }
        return rawResponse.substring(0, MAX_RAW_RESPONSE_LENGTH) + TRUNCATION_MARKER;
    }
}
