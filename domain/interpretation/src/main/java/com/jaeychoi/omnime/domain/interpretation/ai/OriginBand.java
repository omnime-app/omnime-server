package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.Locale;

/**
 * 출처를 <b>두 무리</b>로 가른다. 연동 메신저에서 흘러들어온 것과, 사용자가 스스로 보낸 것.
 *
 * <p>이 구분이 필요한 이유는 <b>같은 무리 안에서만 거리를 재는 것이 맞기 때문이다.</b> 슬랙에서 온
 * 요청이 슬랙에서 온 일정을 가리킬 가능성은 그 대화가 곧 맥락이라 높지만, 사용자가 앱에 직접 친 말은
 * 어떤 일정에 대해서든 나올 수 있다. 두 무리에 같은 폭의 점수를 주면 약한 신호가 강한 신호와 같은
 * 무게를 갖는다.
 *
 * <p><b>문자열 동등 비교로는 이 판정을 할 수 없다.</b> 손으로 만든 일정의 출처는 {@code null}이고 앱
 * 안 입력 요청의 출처는 {@code "text"}인데, 둘은 같은 경로다. 값이 아니라 무리를 먼저 정해야 그것이
 * 보인다.
 */
enum OriginBand {

    /** 연동한 메신저에서 흘러들어온 것. 값은 제공자 키다. */
    CONNECTED,

    /**
     * 사용자가 스스로 보낸 것. 앱 안 입력과 공유하기가 여기 함께 들어온다 — 둘은 <b>다른 경로지만
     * 같은 무리</b>다. 공유해 둔 일정을 나중에 복사해 앱에 붙여 넣는 일이 실제로 있어, 서로 완전한
     * 남으로 두면 그 연결이 끊긴다.
     */
    USER_SUBMITTED;

    /**
     * 비어 있으면 앱 안 입력이다. 손으로 만든 일정에는 출처가 적히지 않는다.
     *
     * <p>목록을 여기 따로 적지 않고 {@link InterpretationSource#userSubmittedValues()}에 묻는 이유는
     * <b>자동화 설정이 "사용자가 보낸 것인가"를 물을 때 쓰는 그 목록과 같은 물음이기 때문이다.</b>
     * 두 곳에 적어 두면 모달리티가 늘 때 한쪽만 바뀐다.
     */
    static OriginBand of(String platform) {
        if (platform == null || platform.isBlank()) {
            return USER_SUBMITTED;
        }
        return InterpretationSource.userSubmittedValues().contains(platform.toLowerCase(Locale.ROOT))
                ? USER_SUBMITTED
                : CONNECTED;
    }
}
