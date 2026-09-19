package com.jaeychoi.omnime.domain.interpretation.ai;

/**
 * 사용자가 스스로 보낸 입력이 앱의 <b>어디로</b> 들어왔는지.
 *
 * <p>연동 메신저는 이 축에 없다 — 그것은 사용자가 보낸 것이 아니라 흘러들어온 것이고, 출처가 제공자
 * 키다. 이 enum이 가르는 것은 "사용자가 명시적으로 보낸 경로"뿐이다.
 *
 * <p><b>공유하기는 어느 앱에서 왔는지 알 수 없다.</b> iOS 공유 확장에는 호출한 앱을 알려주는 공개
 * API가 없고, 실제로 받아 보니 카카오톡은 {@code public.plain-text} 하나만 넘긴다 — 자기를 밝히는
 * 값을 붙이지 않는다. 그래서 "밖에서 왔다"까지만 남기고 앱 이름은 지어내지 않는다.
 */
public enum InterpretationEntryPoint {
    /** 앱 안에서 직접 쓴 것. */
    DIRECT,
    /** 다른 앱에서 공유 시트로 보낸 것. */
    SHARE,
    /**
     * 앱 안에서 말로 한 것. 받아쓰기는 기기에서 끝나고 서버에는 글만 온다 — 모달리티로는 텍스트지만,
     * 사용자가 자동화 모드를 따로 정할 수 있어야 해서 문을 따로 둔다.
     */
    VOICE;

    /**
     * 요청이 자칭한 값을 받아 준다. <b>클라이언트가 댈 수 있는 것은 공유하기와 음성뿐이다</b> — 그
     * 밖의 값은 {@code "slack"}까지 전부 앱 안 입력으로 본다. 둘 다 앱이 스스로 아는 문이라 요청이
     * 자칭해도 남의 출처를 빌리는 일이 없다.
     *
     * <p>연동 출처는 서버가 받아 둔 메시지에서만 나온다. 요청 본문이 그것을 자칭하게 두면 유사도
     * 판정이 지어낸 출처를 믿고 남의 일정을 가리킨다. 그래서 여기서 닫는다.
     */
    public static InterpretationEntryPoint claimed(String value) {
        if (SHARE.name().equalsIgnoreCase(value)) {
            return SHARE;
        }
        return VOICE.name().equalsIgnoreCase(value) ? VOICE : DIRECT;
    }
}
