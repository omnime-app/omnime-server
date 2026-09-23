package com.jaeychoi.omnime.app.api.config;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;
import com.jaeychoi.omnime.domain.appversion.AppVersionPolicyChangeLog;

import lombok.RequiredArgsConstructor;

/**
 * {@code domain:appversion}의 변경 기록을 관리 콘솔의 감사 로그에 잇는다. 감사 로그의 대상 칸은 UUID라 플랫폼
 * 이름에서 늘 같은 UUID를 만든다 — 테마와 같은 방식이다({@link AdminColorThemeChangeLog}).
 */
@RequiredArgsConstructor
class AdminAppVersionPolicyChangeLog implements AppVersionPolicyChangeLog {

    static final String TARGET_TYPE = "app_version_policy";

    private final RecordAdminAction audit;

    @Override
    public void edited(UUID adminId, String platform, String ip) {
        audit.record(adminId, AdminAuditAction.EDIT_APP_VERSION_POLICY, TARGET_TYPE, targetOf(platform), ip);
    }

    static UUID targetOf(String platform) {
        return UUID.nameUUIDFromBytes((TARGET_TYPE + ":" + platform).getBytes(StandardCharsets.UTF_8));
    }
}
