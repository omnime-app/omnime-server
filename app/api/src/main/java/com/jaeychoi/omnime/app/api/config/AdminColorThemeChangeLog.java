package com.jaeychoi.omnime.app.api.config;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;
import com.jaeychoi.omnime.domain.theme.manage.ColorThemeChangeLog;

import lombok.RequiredArgsConstructor;

/**
 * {@code domain:theme}의 변경 기록을 관리 콘솔의 감사 로그에 잇는다. 두 도메인을 함께 아는 곳이 여기뿐이다.
 *
 * <p>감사 로그의 대상 칸은 UUID인데 테마의 이름은 글자다({@code latte}). 그래서 이름에서 늘 같은 UUID를
 * 만든다({@link #targetOf}) — 같은 테마의 기록은 같은 대상으로 모이고, 이름만 알면 다시 계산해 찾을 수 있다.
 */
@RequiredArgsConstructor
class AdminColorThemeChangeLog implements ColorThemeChangeLog {

    static final String TARGET_TYPE = "color_theme";

    private final RecordAdminAction audit;

    @Override
    public void created(UUID adminId, String themeId, String ip) {
        audit.record(adminId, AdminAuditAction.CREATE_COLOR_THEME, TARGET_TYPE, targetOf(themeId), ip);
    }

    @Override
    public void edited(UUID adminId, String themeId, String ip) {
        audit.record(adminId, AdminAuditAction.EDIT_COLOR_THEME, TARGET_TYPE, targetOf(themeId), ip);
    }

    static UUID targetOf(String themeId) {
        return UUID.nameUUIDFromBytes((TARGET_TYPE + ":" + themeId).getBytes(StandardCharsets.UTF_8));
    }
}
