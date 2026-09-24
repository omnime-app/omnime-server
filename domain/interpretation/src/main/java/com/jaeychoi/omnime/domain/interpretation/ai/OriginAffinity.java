package com.jaeychoi.omnime.domain.interpretation.ai;

/**
 * 요청과 후보가 <b>얼마나 같은 데서 왔는지</b>를 0~1로 잰다. 대상 판정의 출처 항이 이 값이다.
 *
 * <p>가산점이지 벌점이 아니다. 0은 "다른 데서 왔다"가 아니라 "여기서 보탤 근거가 없다"는 뜻이고,
 * 그때는 질의와 시각이 판정을 이끈다.
 *
 * <p><b>있는 표시가 맞은 것만 점수가 된다.</b> 공유하기로 들어왔다는 것은 실제로 남은 표시라 그것이
 * 맞으면 무언가를 안 것이지만, 앱 안 입력끼리 맞는 것은 <b>양쪽 다 아무 표시가 없다는 뜻뿐이다</b> —
 * 여권이 없는 두 사람을 같은 나라 사람이라고 하는 것과 같다. 손으로 만든 일정이 대다수라, 없음끼리
 * 맞은 것에 점수를 주면 거의 모든 후보의 점수가 함께 올라간다.
 *
 * <p>그것이 왜 위험한지는 <b>이 값이 절대 문턱과 같은 축에 얹히기 때문이다.</b> 모든 후보가 함께
 * 오르면 순서는 그대로인데 통과선만 조용히 내려간다 — 실제로 취소 문턱(0.7)을 못 넘던 0.675짜리
 * 후보가 넘어서는 것을 테스트가 잡았다. 순서를 바꾸려고 넣은 항이 통과선을 옮기는 것은 이 항이 할
 * 일이 아니다.
 *
 * <p>여기 있는 숫자는 <b>재어서 얻은 값이 아니다.</b> "거친 신호가 정확한 신호를 이기지 않는다"는
 * 순서만 지킨 시작값이고, 실제로 흐르는 대화를 보고서야 옮길 수 있다.
 */
final class OriginAffinity {

    /**
     * 같은 제공자의 같은 방. 가장 정확한 신호다 — 한 방에서 오간 말은 대개 그 방에서 나온 일정을
     * 가리킨다.
     */
    private static final double SAME_ROOM = 1;

    /**
     * 같은 제공자인데 한쪽이 방을 모른다. <b>같은 방과 거의 같게 둔다.</b> 방을 모르는 것은 "다른
     * 방이더라"는 증거가 아니라 아무것도 알아내지 못했다는 뜻이고, 그때 판정은 방 축이 생기기 전과
     * 같아야 한다.
     *
     * <p>방 컬럼이 생기기 전에 쌓인 일정과 방을 못 푼 요청이 전부 이 자리로 온다. 이 값을 낮게 두면
     * <b>아무것도 배우지 않았는데 연동 신호만 통째로 약해진다</b> — 되메울 수 없는 행들이라 그 약화는
     * 영영 남는다. 새 축이 벌리는 것은 <b>방이 다르다는 것을 알아냈을 때뿐이어야 한다.</b>
     */
    private static final double ROOM_UNKNOWN = 0.85;

    /** 같은 제공자의 다른 방. 같은 슬랙이라는 것 말고는 공통점이 없어 사실상 약한 반증이다. */
    private static final double DIFFERENT_ROOM = 0.25;

    /**
     * 공유하기끼리. 둘 다 밖에서 왔다는 표시가 실제로 남아 있고 그것이 맞았다 — 다만 어느 앱이었는지는
     * 양쪽 다 모르므로 연동 출처가 맞은 것만큼 강하지 않다.
     */
    private static final double SHARED_PATH = 0.4;

    /**
     * 한쪽은 공유하기, 다른 쪽은 앱 안 입력. <b>사용자가 경로를 바꿔 가며 말한 것이다</b> — 공유해 둔
     * 일정을 나중에 복사해 앱에 붙여 넣는 일이 실제로 있어 상관이 0은 아니지만, 같은 경로만큼은 아니다.
     */
    private static final double CROSSED_USER_PATH = 0.2;

    /**
     * 여기서 보탤 근거가 없다. 무리를 넘었거나(손으로 만든 일정을 슬랙 대화가 가리키는 경우), 다른
     * 제공자이거나(슬랙에서 온 말과 디스코드에서 온 일정), 양쪽 다 아무 표시가 없거나.
     *
     * <p><b>벌점이 아니라 0이다.</b> 어느 쪽도 "다른 데서 왔다"는 반증이 아니라 이 항으로는 아무것도
     * 말할 수 없다는 뜻이고, 그때 판정은 질의와 시각이 이끈다.
     */
    private static final double UNRELATED = 0;

    private OriginAffinity() {}

    /**
     * 앱 안에서 넣은 요청인지 — 사용자 경로이면서 공유하기가 아닌 것(글·사진·음성, 출처 모름). 이런 요청은 어떤 후보와도
     * 출처 항이 0이라 잴 것이 없다. 메신저와 공유하기는 출처가 말해 주는 것이 있다.
     */
    static boolean isInsideTheApp(InterpretationOrigin request) {
        return request == null
                || (OriginBand.of(request.platform()) == OriginBand.USER_SUBMITTED && !isShare(request.platform()));
    }

    static double between(InterpretationOrigin request, InterpretationOrigin candidate) {
        OriginBand requested = OriginBand.of(request.platform());
        if (requested != OriginBand.of(candidate.platform())) {
            return UNRELATED;
        }
        return requested == OriginBand.CONNECTED ? connected(request, candidate) : userSubmitted(request, candidate);
    }

    private static double connected(InterpretationOrigin request, InterpretationOrigin candidate) {
        if (!request.platform().equalsIgnoreCase(candidate.platform())) {
            return UNRELATED;
        }
        if (!request.knowsRoom() || !candidate.knowsRoom()) {
            return ROOM_UNKNOWN;
        }
        return request.room().equalsIgnoreCase(candidate.room()) ? SAME_ROOM : DIFFERENT_ROOM;
    }

    /**
     * 사용자 무리의 경로는 <b>공유하기냐 앱 안 입력이냐 둘뿐이다.</b> 모달리티는 경로가 아니다 —
     * 앱에서 타이핑한 것과 앱에서 사진을 붙인 것은 같은 경로로 들어온 같은 습관이다. <b>음성도 앱 안
     * 입력이다.</b> 자동화 설정에서는 따로 고를 수 있게 문을 갈랐지만, 말로 했든 쳤든 같은 자리에서 나온
     * 말이고 밖에서 왔다는 표시는 없다. 음성끼리에 점수를 주면 없음끼리 맞은 것에 점수를 주는 것과 같다.
     *
     * <p><b>앱 안 입력끼리는 0이다.</b> 둘 다 표시가 없다는 것은 알아낸 것이 없다는 뜻이고, 그 자리에
     * 점수를 주면 대다수 후보가 함께 올라 통과선만 내려간다.
     */
    private static double userSubmitted(InterpretationOrigin request, InterpretationOrigin candidate) {
        boolean requestShared = isShare(request.platform());
        boolean candidateShared = isShare(candidate.platform());
        if (requestShared && candidateShared) {
            return SHARED_PATH;
        }
        return requestShared || candidateShared ? CROSSED_USER_PATH : UNRELATED;
    }

    private static boolean isShare(String platform) {
        return InterpretationSource.SHARE.equalsIgnoreCase(platform);
    }
}
