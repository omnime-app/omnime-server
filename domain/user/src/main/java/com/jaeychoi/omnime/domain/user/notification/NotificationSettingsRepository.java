package com.jaeychoi.omnime.domain.user.notification;

import java.util.Optional;
import java.util.UUID;

public interface NotificationSettingsRepository {

    Optional<NotificationSettings> findByUserId(UUID userId);

    /**
     * 패치가 지목한 칸만 쓴다. 행이 없으면 {@link NotificationSettingsPatch#values()}로 만든다(upsert).
     *
     * <p><b>읽고-고쳐-쓰기를 대신하는 자리다.</b> 최초 생성과 변경을 한 문장으로 처리해야 두 요청이
     * 같은 사용자의 첫 설정을 동시에 만들 때 한쪽이 기본키 충돌로 죽지 않고, 지목한 칸만 써야 서로
     * 다른 스위치를 동시에 끈 두 요청 중 하나가 조용히 사라지지 않는다.
     *
     * <p>돌려주는 값은 쓰기가 끝난 뒤의 행이다 — 이 요청이 쓰지 않은 칸은 다른 요청이 바꿔 놓았을 수
     * 있으므로, 넘긴 값이 아니라 저장된 값을 봐야 한다.
     */
    NotificationSettings apply(NotificationSettingsPatch patch);
}
