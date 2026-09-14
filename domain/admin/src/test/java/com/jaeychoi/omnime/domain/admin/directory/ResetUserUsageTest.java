package com.jaeychoi.omnime.domain.admin.directory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.InMemoryAdminAuditLogRepository;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;

/** 초기화가 실제로 남은 경우에만, 반드시 누가 누구를 풀어 줬는지가 기록된다는 것을 고정한다. */
class ResetUserUsageTest {

    private static final Instant NOW = Instant.parse("2026-09-12T09:00:00Z");
    private static final String IP = "203.0.113.7";
    private static final UUID MEMBER_ID = UUID.randomUUID();

    private final InMemoryAdminAuditLogRepository logs = new InMemoryAdminAuditLogRepository();
    private final List<String> recorded = new ArrayList<>();
    private final UserUsageResets resets = (userId, adminId, resetAt) -> {
        if (!Set.of(MEMBER_ID).contains(userId)) {
            return false;
        }
        recorded.add(userId + "@" + resetAt);
        return true;
    };
    private final ResetUserUsage resetUserUsage = new ResetUserUsage(
            resets, new RecordAdminAction(logs, Clock.fixed(NOW, ZoneOffset.UTC)), Clock.fixed(NOW, ZoneOffset.UTC));
    private final UUID adminId = UUID.randomUUID();

    @Test
    @DisplayName("초기화하면 그 시각이 남고 누가 누구를 풀어 줬는지 감사 로그에 남는다")
    void recordsTheResetAndWhoDidIt() {
        resetUserUsage.reset(adminId, MEMBER_ID, IP);

        assertThat(recorded).containsExactly(MEMBER_ID + "@" + NOW);
        assertThat(logs.appended()).singleElement().satisfies(log -> {
            assertThat(log.adminId()).isEqualTo(adminId);
            assertThat(log.action()).isEqualTo(AdminAuditAction.RESET_USER_USAGE);
            assertThat(log.targetType()).isEqualTo("user");
            assertThat(log.targetId()).isEqualTo(MEMBER_ID);
            assertThat(log.ip()).isEqualTo(IP);
        });
    }

    /** 없거나 탈퇴한 회원을 짚은 요청은 기록하지 않는다. 실제 초기화와 헛짚음이 같은 무게로 섞이면 안 된다. */
    @Test
    @DisplayName("없거나 탈퇴한 회원이면 404로 가는 예외이고 아무것도 남지 않는다")
    void refusesAMemberWhoIsNotThere() {
        UUID stranger = UUID.randomUUID();

        assertThatThrownBy(() -> resetUserUsage.reset(adminId, stranger, IP))
                .isInstanceOf(AdminUserNotFoundException.class);
        assertThat(recorded).isEmpty();
        assertThat(logs.appended()).isEmpty();
    }
}
