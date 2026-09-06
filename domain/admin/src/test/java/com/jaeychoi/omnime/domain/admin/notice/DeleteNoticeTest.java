package com.jaeychoi.omnime.domain.admin.notice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.AdminAuditLog;
import com.jaeychoi.omnime.domain.admin.InMemoryAdminAuditLogRepository;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;

/**
 * 삭제는 되돌릴 수 없으므로 <b>기록이 특히 중요하다</b> — 지워진 뒤에는 그 글이 있었다는 사실을
 * 이 로그 말고는 말할 자리가 없다.
 */
class DeleteNoticeTest {

    private static final Instant NOW = Instant.parse("2026-09-06T09:00:00Z");

    private InMemoryAdminNoticeRepository notices;
    private InMemoryAdminAuditLogRepository logs;
    private DeleteNotice deleteNotice;
    private UUID adminId;
    private UUID noticeId;

    @BeforeEach
    void setUp() {
        notices = new InMemoryAdminNoticeRepository();
        logs = new InMemoryAdminAuditLogRepository();
        deleteNotice = new DeleteNotice(notices, new RecordAdminAction(logs, Clock.fixed(NOW, ZoneOffset.UTC)));
        adminId = UUID.randomUUID();
        noticeId = UUID.randomUUID();
        notices.store(AdminNoticeFixtures.published(noticeId, NOW));
    }

    @Test
    @DisplayName("지우면 DELETE_NOTICE가 남는다")
    void recordsWhoDeletedIt() {
        deleteNotice.delete(adminId, noticeId, "203.0.113.7");

        assertThat(notices.has(noticeId)).isFalse();
        assertThat(logs.appended())
                .singleElement()
                .extracting(
                        AdminAuditLog::adminId,
                        AdminAuditLog::action,
                        AdminAuditLog::targetType,
                        AdminAuditLog::targetId)
                .containsExactly(adminId, AdminAuditAction.DELETE_NOTICE, "notice", noticeId);
    }

    /**
     * <b>없는 것을 지워 달라는 요청은 404다.</b> 조용히 성공으로 답하면 운영자는 지웠다고 믿는데
     * 화면에는 그대로 남아 있는 상태가 생긴다 — 여기에는 되돌리기가 없다.
     */
    @Test
    @DisplayName("없는 공지를 지우려 하면 404이고 기록도 남지 않는다")
    void refusesToDeleteWhatIsNotThere() {
        assertThatThrownBy(() -> deleteNotice.delete(adminId, UUID.randomUUID(), "203.0.113.7"))
                .isInstanceOf(AdminNoticeNotFoundException.class);

        assertThat(logs.appended()).isEmpty();
    }

    /** 두 번째 삭제도 없는 것을 지우는 것이다. 첫 번째만 성공해야 기록과 실제가 어긋나지 않는다. */
    @Test
    void deletesOnlyOnce() {
        deleteNotice.delete(adminId, noticeId, "203.0.113.7");

        assertThatThrownBy(() -> deleteNotice.delete(adminId, noticeId, "203.0.113.7"))
                .isInstanceOf(AdminNoticeNotFoundException.class);
        assertThat(logs.appended()).hasSize(1);
    }
}
