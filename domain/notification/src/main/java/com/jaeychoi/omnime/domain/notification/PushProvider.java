package com.jaeychoi.omnime.domain.notification;

/**
 * 푸시를 실제로 배달하는 곳.
 *
 * <p>플랫폼과 따로 두는 이유는 둘이 일대일이 아니기 때문이다. iOS는 APNs지만 안드로이드는 FCM이고,
 * FCM은 안드로이드 토큰뿐 아니라 iOS 토큰도 중계할 수 있다. 하나로 합치면 "어느 호스트로 보내는가"를
 * 플랫폼으로 추측하게 되고, 그 추측이 틀리는 날 조용히 실패한다.
 */
public enum PushProvider {
    APNS,
    FCM
}
