package com.jaeychoi.omnime.domain.interpretation.ai;

/**
 * 이 해석이나 확정 일정이 <b>어디서</b> 왔는지. 출처 키 하나와, 연동 메신저라면 그 대화방까지.
 *
 * <p>{@link InterpretationSource}가 "어느 출처인가"라면 이쪽은 "그 출처의 어디인가"까지다. 둘을 한
 * 타입으로 합치지 않는 이유는 <b>출처는 잡에 적히고 방은 받아 둔 메시지에 적히기 때문이다</b> — 두
 * 값이 나는 자리가 다르고, 방은 끝내 못 풀 수도 있다.
 *
 * <p>{@code domain:schedule}의 {@code ScheduleOrigin}과 모양이 겹치지만 합치지 않는다.
 * {@code domain:interpretation}은 그 모듈을 알지 못하고, 판정에 필요한 것은 여기 둘뿐이다 —
 * {@link InterpretationSource}가 자동화 설정의 입력 출처와 같은 이유로 갈라져 있는 것과 같다.
 *
 * <p><b>{@code platform}이 비어 있으면 앱 안 입력이다.</b> 손으로 만든 일정에는 출처가 적히지 않아
 * {@code null}이고, 앱에서 곧바로 넣은 요청의 출처는 모달리티 이름({@code "text"})이다. 둘은 같은
 * 경로인데 값이 달라, <b>문자열을 맞대 보는 것으로는 같다는 것을 알 수 없다</b> — 그 판정은
 * {@link OriginBand}가 한다.
 */
public record InterpretationOrigin(String platform, String room) {

    private static final InterpretationOrigin DIRECT = new InterpretationOrigin(null, null);

    /** 앱 안에서 만들어져 남길 출처가 없는 것. 손으로 만든 일정이 여기 해당한다. */
    public static InterpretationOrigin direct() {
        return DIRECT;
    }

    /** 방을 모르는 출처. 공유하기와 앱 안 입력에는 방이 없고, 연동이라도 못 풀 때가 있다. */
    public static InterpretationOrigin of(String platform) {
        return new InterpretationOrigin(platform, null);
    }

    public static InterpretationOrigin of(String platform, String room) {
        return new InterpretationOrigin(platform, room);
    }

    /**
     * 방까지 아는지. <b>빈 문자열도 모르는 것으로 본다</b> — 제공자가 빈 값을 실어 보내면 그 빈 값끼리
     * 맞아떨어져 서로 남남인 두 일정이 같은 방으로 묶인다.
     */
    boolean knowsRoom() {
        return room != null && !room.isBlank();
    }
}
