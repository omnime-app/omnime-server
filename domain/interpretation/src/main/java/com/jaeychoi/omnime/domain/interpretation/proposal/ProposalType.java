package com.jaeychoi.omnime.domain.interpretation.proposal;

/**
 * AI 제안이 요청하는 조치. <b>무엇을 하자는 제안인가</b>만 담는다.
 *
 * <p>왜 사용자에게 묻는지는 {@link ProposalReviewReason}이 따로 든다. 예전에는 신뢰도 미달이 이 값을
 * {@code NEEDS_REVIEW}로 덮어써서 그 제안이 원래 생성이었는지 취소였는지가 사라졌다. 생성만 있을
 * 때는 드러나지 않았지만, 변경·취소가 더해지면 취소 제안에 "추가하기"가 붙는다 — 조치와 확인 사유는
 * 서로를 대신할 수 없는 두 축이다.
 *
 * <p>{@code domain:user}의 {@code ScheduleActionType}과 값이 같다. 자동화 설정은 조치별로 판정하므로
 * ({@code SEMI_AUTOMATIC}은 생성만 자동) 두 열거형이 어긋나면 그 판정이 통째로 어긋난다.
 */
public enum ProposalType {
    CREATE,
    UPDATE,
    CANCEL;

    /**
     * 모델이 답한 조치를 읽는다. <b>모르는 값과 빈 값은 생성이다.</b>
     *
     * <p>열거형으로 바로 역직렬화하지 않는 이유는 {@code recurrence}와 같다 — 모델이 셋 밖의 무언가를
     * 돌려주면 Jackson이 죽는데, 조치 하나 때문에 제목·시각까지 멀쩡한 해석을 통째로 버릴 이유가 없다.
     *
     * <p>기울이는 쪽이 생성인 이유는 <b>덜 위험한 쪽</b>이기 때문이다. 변경·취소로 잘못 읽으면 있던
     * 일정이 건드려지지만, 생성으로 잘못 읽으면 일정이 하나 더 생길 뿐이고 사용자가 지우면 된다.
     */
    public static ProposalType of(String value) {
        if (value == null) {
            return CREATE;
        }
        for (ProposalType type : values()) {
            if (type.name().equalsIgnoreCase(value.trim())) {
                return type;
            }
        }
        return CREATE;
    }
}
