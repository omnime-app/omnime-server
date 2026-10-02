package com.jaeychoi.omnime.domain.notification;

/**
 * 사용자 한 명에게 보낸 결과. 기기 몇 대를 향했고 그중 몇 대를 제공자가 받았는지다.
 *
 * <p><b>"받았다"는 제공자가 받았다는 뜻이다.</b> APNs가 200으로 답한 수이고, 사용자가 알림을 실제로 봤는지는
 * 아니다. 그 너머는 우리가 알 수 없다.
 *
 * <p>기기 단위의 실패는 여전히 어댑터가 삼킨다({@link PushGateway}). 여기에 실리는 것은 그 결과의 수뿐이다 —
 * 광고성 푸시처럼 몇 명에게 닿았는지를 남겨야 하는 발송이 그 수를 물을 길이 없어서 생긴 값이다.
 */
public record PushDelivery(int devices, int accepted) {

    /** 보낼 기기가 없었다. 자격 증명이 없어 아무것도 보내지 않은 경우도 같다. */
    public static final PushDelivery NONE = new PushDelivery(0, 0);

    public PushDelivery {
        if (devices < 0 || accepted < 0 || accepted > devices) {
            throw new IllegalArgumentException("Invalid push delivery: " + accepted + " of " + devices);
        }
    }

    /** 한 대라도 받았으면 그 사람에게는 닿은 것이다. */
    public boolean delivered() {
        return accepted > 0;
    }
}
