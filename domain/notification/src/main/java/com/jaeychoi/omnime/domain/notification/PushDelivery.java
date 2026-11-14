package com.jaeychoi.omnime.domain.notification;

/**
 * 사용자 한 명에게 보낸 결과. 기기 몇 대를 향했고, 그중 몇 대를 제공자가 받았고, 받지 못한 기기 중 몇 대가 <b>다시 보내면 닿을 수 있는</b>
 * 실패였는지다.
 *
 * <p><b>"받았다"는 제공자가 받았다는 뜻이다.</b> APNs가 200으로 답한 수이고, 사용자가 알림을 실제로 봤는지는
 * 아니다. 그 너머는 우리가 알 수 없다.
 *
 * <p><b>다시 보낼 실패와 끝난 실패를 가른다.</b> 연결이 안 됐거나, 답을 기다리다 시간이 넘었거나, 제공자가 바쁘다고(429·5xx) 한 것은
 * 잠시 뒤 다시 보내면 닿는다. 토큰이 끝났거나 요청이 틀렸다는 답(그 밖의 4xx)은 몇 번을 보내도 같다. 이 둘을 같은 "못 받음"으로 돌려주면
 * 부르는 쪽은 다시 보낼지 정할 수 없고, 그러면 일시적인 실패 하나가 영구 누락이 된다.
 *
 * <p><b>시간 초과도 다시 보낼 실패다.</b> 제공자가 받았는데 답만 늦었을 수 있어 다시 보내면 두 번 갈 수 있다 — 그 중복은 같은 알림
 * 표식({@code collapseId})으로 기기에서 하나로 덮고, 빠지는 쪽을 막는다(일정 알림은 누락이 중복보다 나쁘다).
 */
public record PushDelivery(int devices, int accepted, int retryable) {

    /** 보낼 기기가 없었다. 자격 증명이 없어 아무것도 보내지 않은 경우도 같다. */
    public static final PushDelivery NONE = new PushDelivery(0, 0, 0);

    public PushDelivery {
        if (devices < 0 || accepted < 0 || retryable < 0 || accepted + retryable > devices) {
            throw new IllegalArgumentException(
                    "Invalid push delivery: " + accepted + " accepted, " + retryable + " retryable of " + devices);
        }
    }

    /** 다시 보낼 실패가 없는 결과. 받은 기기와 끝난 실패만 있다. */
    public PushDelivery(int devices, int accepted) {
        this(devices, accepted, 0);
    }

    /** 한 대라도 받았으면 그 사람에게는 닿은 것이다. */
    public boolean delivered() {
        return accepted > 0;
    }

    /**
     * 아무 기기도 받지 않았는데 다시 보내면 닿을 수 있는 기기가 있다. <b>사용자 단위로 판정한다</b> — 한 대라도 받았으면 다시 보내지 않는다.
     * 다시 보내면 받은 기기에서 또 울리고, 못 받은 기기만 골라 보내려면 기기마다 기록을 따로 두어야 한다.
     */
    public boolean worthRetrying() {
        return accepted == 0 && retryable > 0;
    }
}
