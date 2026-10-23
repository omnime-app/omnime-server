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
 * (취소는 자동 모드에서도 묻고, 변경은 생성보다 높은 확신을 넘어야 한다) 두 열거형이 어긋나면 그 판정이
 * 통째로 어긋난다.
 */
public enum ProposalType {
    CREATE,
    UPDATE,
    CANCEL,
    /**
     * 이미 있는 일정에 <b>하위 작업을 채운다.</b> 일정 자체는 바뀌지 않는다.
     *
     * <p>앞의 셋과 한 열거형에 두는 이유는 <b>같은 제안이기 때문이다</b> — AI가 읽고, 제안하고,
     * 사용자가 수락하거나 무시한다. "수락하면 일정이 생긴다"가 이 값으로 흐려지는 것이 아니라,
     * 그 말은 이미 참이 아니었다: {@code CANCEL}은 수락하면 일정이 <b>사라진다</b>. 한 값 아래에
     * 서로 다른 반영 경로 셋이 이미 있고, 이것이 넷째다.
     *
     * <p>말·글로 "하위 작업 추가해 줘"라고 하거나 일정 분석이 메모 속 할 일을 찾으면, 모델이 {@code STEPS}로 답한 것 중
     * <b>더하기만 있는</b> 것이 이 값이 된다. {@link #of(String)}가 만들어 내지는 않는다.
     */
    ADD_STEPS,
    /**
     * 이미 있는 일정의 하위 작업을 <b>고친다</b> — 이름 바꾸기·지우기·체크·체크 풀기(더하기가 함께 올
     * 수 있다). 말·글로 온 {@code STEPS} 중 더하기 말고도 무엇이 있는 것이다.
     *
     * <p>{@link #ADD_STEPS}와 가르는 이유는 <b>옛 앱이 이 값을 모르기 때문이다.</b> 더하기만 있는 것은
     * 옛 카드가 그대로 그리고, 고치기는 새 카드가 있어야 그릴 수 있다. 옛 앱이 받지 않게 막는 것은
     * 해석 잡이 한다({@code acceptsStepEdits}).
     */
    EDIT_STEPS,
    /**
     * 이미 있는 <b>여정의 코스</b>를 고친다 — 곳을 더하고, 날·시각·이름·장소를 바꾸고, 뺀다("강릉 여행 둘째 날 3시에 경포대 추가",
     * "초당 순두부 빼줘"). 여정 자체(기간·이름)는 바뀌지 않는다. 모델이 {@code COURSE}로 답한 것이다.
     *
     * <p><b>언제나 확인을 받는다</b>(2026-09-29 결정 D12) — 자동 모드여도 반영하지 않는다. 한 마디가 여러 곳을 한꺼번에 고치고, 곳을
     * 이름으로 찾는 일은 여정 찾기보다 틀리기 쉽다.
     */
    EDIT_COURSE,
    /**
     * 나에게 온 모임 일정 참여 요청에 답한다(AI 대화 "토요일 러닝 갈게"). 대상은 그 모임 일정, 답은 {@code inviteAnswer}. 초안은 카드에 보일
     * 제목·때만 들고, 응답에는 싣지 않는다 — 옛 앱은 모르는 종류를 새 일정으로 읽어 초안이 있으면 만들기 카드로 그린다.
     */
    ANSWER_INVITE;

    /** 하위 작업을 건드리는 제안인가. 일정 자체는 바뀌지 않는다. */
    public boolean touchesSteps() {
        return this == ADD_STEPS || this == EDIT_STEPS;
    }

    /** 여정의 코스를 건드리는 제안인가. 일정 자체는 바뀌지 않는다. */
    public boolean touchesCourse() {
        return this == EDIT_COURSE;
    }

    /**
     * 모델이 답한 조치를 읽는다. <b>모르는 값과 빈 값은 생성이다.</b>
     *
     * <p>열거형으로 바로 역직렬화하지 않는 이유는 {@code recurrence}와 같다 — 모델이 셋 밖의 무언가를
     * 돌려주면 Jackson이 죽는데, 조치 하나 때문에 제목·시각까지 멀쩡한 해석을 통째로 버릴 이유가 없다.
     *
     * <p>하위 작업 조치는 여기서 나오지 않는다. 모델이 {@code STEPS}로 답하면 무엇이 담겼는지를 보고
     * {@code InterpretedSchedule}이 둘 중 하나로 가른다.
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
