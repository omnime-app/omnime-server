package com.jaeychoi.omnime.domain.admin.inquiry;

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
 * 문의 본문을 실제로 읽은 순간이 기록되는지를 고정한다. 목록이 본문을 싣지 않는 것과 이 기록은
 * 한 쌍이라, 한쪽이 빠지면 콘솔을 훑는 것만으로 전 문의를 읽고도 아무 자국이 남지 않는다.
 */
class GetAdminInquiryTest {

    private static final Instant NOW = Instant.parse("2026-09-05T09:00:00Z");

    private InMemoryAdminInquiryRepository inquiries;
    private InMemoryAdminAuditLogRepository logs;
    private GetAdminInquiry getAdminInquiry;
    private UUID adminId;

    @BeforeEach
    void setUp() {
        inquiries = new InMemoryAdminInquiryRepository();
        logs = new InMemoryAdminAuditLogRepository();
        getAdminInquiry = new GetAdminInquiry(inquiries, new RecordAdminAction(logs, Clock.fixed(NOW, ZoneOffset.UTC)));
        adminId = UUID.randomUUID();
    }

    @Test
    @DisplayName("상세를 열면 감사 로그가 남는다")
    void recordsTheMomentTheInquiryIsOpened() {
        UUID inquiryId = UUID.randomUUID();
        inquiries.store(AdminInquiryFixtures.received(inquiryId, NOW));

        assertThat(getAdminInquiry.byId(adminId, inquiryId, "203.0.113.7").content())
                .isEqualTo("카카오로 로그인하면 튕깁니다");
        assertThat(logs.appended())
                .singleElement()
                .extracting(AdminAuditLog::action, AdminAuditLog::targetType, AdminAuditLog::targetId)
                .containsExactly(AdminAuditAction.VIEW_INQUIRY, "inquiry", inquiryId);
    }

    /**
     * 없는 id를 훑는 것만으로 기록이 쌓이면 실제 열람과 헛짚음이 같은 무게로 섞인다. 그래서 찾은
     * 뒤에 남긴다.
     */
    @Test
    @DisplayName("없는 문의를 짚은 것은 열람으로 남기지 않는다")
    void doesNotRecordAMiss() {
        assertThatThrownBy(() -> getAdminInquiry.byId(adminId, UUID.randomUUID(), "203.0.113.7"))
                .isInstanceOf(AdminInquiryNotFoundException.class);

        assertThat(logs.appended()).isEmpty();
    }
}
