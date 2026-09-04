package com.jaeychoi.omnime.domain.notification;

import java.util.List;
import java.util.UUID;

public interface DeviceTokenRepository {

    /**
     * 같은 {@code (provider, token)}이 이미 있으면 그 행을 갱신한다. 소유자가 바뀌었으면 소유자도 함께
     * 옮긴다 — 한 기기의 수신 주소는 하나이고, 그 기기에 마지막으로 로그인한 사람의 것이다.
     */
    DeviceToken register(DeviceToken deviceToken);

    /** 발송 대상. 제공자별로 보내는 곳이 다르므로 제공자로 좁혀 읽는다. */
    List<DeviceToken> findAllByUserIdAndProvider(UUID userId, PushProvider provider);

    /** 사용자가 로그아웃하며 자기 기기의 토큰을 놓는다. 자기 것이 아니면 아무 일도 하지 않는다. */
    void deleteByUserIdAndProviderAndToken(UUID userId, PushProvider provider, String token);

    /**
     * 제공자가 "이 토큰은 더 이상 유효하지 않다"고 답한 행을 지운다. 소유자를 묻지 않는 이유는 그
     * 판정이 사용자가 아니라 토큰에 대한 것이기 때문이다.
     */
    void deleteByProviderAndToken(PushProvider provider, String token);

    /**
     * 그 사용자의 수신 주소를 제공자와 무관하게 전부 지운다. 탈퇴 정리가 쓰는 자리다.
     *
     * <p>제공자로 좁히지 않는 이유는 발송과 방향이 반대이기 때문이다 —— 보낼 때는 제공자별로 보내는
     * 곳이 다르지만, 놓을 때 하나라도 남으면 그 하나로 발송이 나간다.
     */
    void deleteAllByUserId(UUID userId);
}
