package com.jaeychoi.omnime.domain.user.notification;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

/**
 * 알림 설정 한 번의 쓰기. <b>무엇을 쓸지({@code values})와 어느 칸을 쓸지({@code changed})를 나눠서</b>
 * 들고 있다.
 *
 * <p>둘로 나눈 이유는 행이 있을 때와 없을 때 해야 할 일이 다르기 때문이다. 행이 없으면 {@code values}
 * 전체를 그대로 심어야 하고 —— 그래야 기본값이 무엇인지를 SQL이 아니라 도메인이 정한다 —— 행이
 * 있으면 {@code changed}에 든 칸만 덮어써야 한다. 나머지 칸을 함께 쓰면 그 사이에 다른 요청이 바꾼
 * 값을 이 요청이 읽어 둔 옛 값으로 되돌린다.
 *
 * <p>{@code changed}가 비어 있는 패치는 "없으면 만들고, 있으면 그대로 둔다"는 뜻이다. 최초 조회가
 * 기본값 행을 만드는 자리가 그렇다.
 */
public record NotificationSettingsPatch(NotificationSettings values, Set<NotificationSettingsField> changed) {

    public NotificationSettingsPatch {
        changed = changed.isEmpty() ? Set.of() : Collections.unmodifiableSet(EnumSet.copyOf(changed));
    }

    /** 행이 없을 때만 심는다. 이미 있으면 아무 칸도 바꾸지 않는다. */
    public static NotificationSettingsPatch creating(NotificationSettings values) {
        return new NotificationSettingsPatch(values, Set.of());
    }

    /** 행 전체를 준 값으로 바꾼다. 부분 변경이 아닌 것이 분명한 자리에서만 쓴다. */
    public static NotificationSettingsPatch replacing(NotificationSettings values) {
        return new NotificationSettingsPatch(values, EnumSet.allOf(NotificationSettingsField.class));
    }

    public UUID userId() {
        return values.userId();
    }

    public boolean writes(NotificationSettingsField field) {
        return changed.contains(field);
    }
}
