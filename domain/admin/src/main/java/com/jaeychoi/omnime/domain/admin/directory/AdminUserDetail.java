package com.jaeychoi.omnime.domain.admin.directory;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * 회원 한 명의 상세. <b>이 값을 만드는 조회는 감사 로그를 남긴다</b> — 남의 개인정보를 연 순간이라
 * 누가 언제 누구를 열었는지가 남아야 한다. 목록 조회는 남기지 않는다: 페이지를 넘길 때마다 쌓이면
 * 정작 열람 기록이 묻힌다.
 *
 * <p>단수 {@code maskedEmail}은 목록과 같은 규칙(가장 먼저 연결한 신원)으로 채운다. 화면이 두 곳에서
 * 다른 값을 보여 주면 어느 쪽이 그 사람인지 알 수 없다.
 */
public record AdminUserDetail(
        UUID id,
        String nickname,
        String timezone,
        Instant createdAt,
        String maskedEmail,
        List<String> providers,
        List<AdminUserIdentity> identities,
        String automationMode,
        Double minimumConfidence,
        boolean pushEnabled,
        List<AdminUserIntegration> integrations,
        List<String> calendarSyncProviders,
        AdminUserCounts counts) {}
