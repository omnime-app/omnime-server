package com.jaeychoi.omnime.domain.admin.directory;

import java.time.Clock;
import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;

import lombok.RequiredArgsConstructor;

/**
 * 회원 한 명의 이번 달 AI 일정 변환 사용량을 초기화한다. 콘솔이 회원을 <b>고치는</b> 경로라 감사 로그를
 * 남긴다 — 누가 누구의 한도를 풀어 줬는지가 남아야 한다.
 *
 * <p>없거나 탈퇴한 회원이면 {@link AdminUserNotFoundException}이다. 판정은 쓰기 자체에 붙어 있어서, 읽고
 * 쓰는 사이에 탈퇴해도 초기화가 남지 않는다.
 *
 * <p><b>쓴 뒤에 남긴다.</b> 없는 회원을 짚은 요청까지 기록하면 실제 초기화와 헛짚음이 같은 무게로 섞인다.
 */
@RequiredArgsConstructor
public class ResetUserUsage {

    private final UserUsageResets resets;
    private final RecordAdminAction audit;
    private final Clock clock;

    public void reset(UUID adminId, UUID userId, String ip) {
        if (!resets.reset(userId, adminId, clock.instant())) {
            throw new AdminUserNotFoundException(userId);
        }
        audit.record(adminId, AdminAuditAction.RESET_USER_USAGE, GetAdminUser.TARGET_TYPE, userId, ip);
    }
}
