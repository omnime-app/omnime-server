package com.jaeychoi.omnime.domain.admin.inquiry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.AdminAuditLog;
import com.jaeychoi.omnime.domain.admin.InMemoryAdminAuditLogRepository;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;

/**
 * 답변은 <b>한 번뿐</b>이라는 것과, 그 한 번이 기록에 남는다는 것을 고정한다.
 *
 * <p>답변은 사용자에게 이미 나간 글이다. 덮어쓰기를 열면 사용자가 받은 것과 콘솔에 남은 것이 갈리고,
 * 그러면 "무엇이라고 답했나"를 나중에 답할 수 없다.
 */
class AnswerInquiryTest {

    private static final Instant NOW = Instant.parse("2026-09-05T09:00:00Z");
    private static final String IP = "203.0.113.7";

    private InMemoryAdminInquiryRepository inquiries;
    private InMemoryAdminAuditLogRepository logs;
    private final List<Notice> notices = new ArrayList<>();
    private AnswerInquiry answerInquiry;
    private UUID adminId;

    @BeforeEach
    void setUp() {
        inquiries = new InMemoryAdminInquiryRepository();
        logs = new InMemoryAdminAuditLogRepository();
        answerInquiry = new AnswerInquiry(
                inquiries,
                new RecordAdminAction(logs, Clock.fixed(NOW, ZoneOffset.UTC)),
                (userId, inquiryId, title) -> notices.add(new Notice(userId, inquiryId, title)),
                Clock.fixed(NOW, ZoneOffset.UTC));
        adminId = UUID.randomUUID();
    }

    @Test
    @DisplayName("답을 적으면 답변까지 반영된 상세가 돌아온다")
    void writesTheAnswerAndReturnsTheUpdatedDetail() {
        UUID inquiryId = UUID.randomUUID();
        inquiries.store(AdminInquiryFixtures.received(inquiryId, NOW.minusSeconds(3600)));

        AdminInquiryDetail answered = answerInquiry.answer(adminId, inquiryId, "앱을 최신으로 올려 주세요", IP);

        assertThat(answered)
                .extracting(AdminInquiryDetail::status, AdminInquiryDetail::answer, AdminInquiryDetail::answeredAt)
                .containsExactly("ANSWERED", "앱을 최신으로 올려 주세요", NOW);
    }

    /** 답이 적히면 문의한 사람에게 한 번 알린다 — 제목을 인용하고, 그 사람에게만. */
    @Test
    void tellsTheAskerOnceThatTheAnswerArrived() {
        UUID inquiryId = UUID.randomUUID();
        AdminInquiryDetail received = AdminInquiryFixtures.received(inquiryId, NOW);
        inquiries.store(received);

        answerInquiry.answer(adminId, inquiryId, "확인했습니다", IP);

        assertThat(notices).containsExactly(new Notice(received.userId(), inquiryId, "로그인이 안 됩니다"));
    }

    /** 거절한 답은 알리지 않는다 — 이미 답한 문의에 두 번째 알림이 가면 사용자는 새 답을 찾다 같은 답만 본다. */
    @Test
    void doesNotTellAboutARefusedAnswer() {
        UUID answered = UUID.randomUUID();
        inquiries.store(AdminInquiryFixtures.answered(answered, NOW.minusSeconds(7200), NOW.minusSeconds(3600)));
        UUID raced = UUID.randomUUID();
        inquiries.store(AdminInquiryFixtures.received(raced, NOW));

        assertThatThrownBy(() -> answerInquiry.answer(adminId, answered, "다시 답합니다", IP))
                .isInstanceOf(InquiryAlreadyAnsweredException.class);
        assertThatThrownBy(() -> answerInquiry.answer(adminId, UUID.randomUUID(), "답합니다", IP))
                .isInstanceOf(AdminInquiryNotFoundException.class);
        inquiries.answeredByAnotherAdminMidway();
        assertThatThrownBy(() -> answerInquiry.answer(adminId, raced, "제가 답하겠습니다", IP))
                .isInstanceOf(InquiryAlreadyAnsweredException.class);

        assertThat(notices).isEmpty();
    }

    /** 사용자에게 나가는 글이라 누가 썼는지가 남아야 한다. */
    @Test
    @DisplayName("답변은 감사 로그를 남긴다")
    void recordsWhoAnswered() {
        UUID inquiryId = UUID.randomUUID();
        inquiries.store(AdminInquiryFixtures.received(inquiryId, NOW));

        answerInquiry.answer(adminId, inquiryId, "확인했습니다", IP);

        assertThat(logs.appended())
                .singleElement()
                .extracting(
                        AdminAuditLog::adminId,
                        AdminAuditLog::action,
                        AdminAuditLog::targetType,
                        AdminAuditLog::targetId,
                        AdminAuditLog::ip)
                .containsExactly(adminId, AdminAuditAction.ANSWER_INQUIRY, "inquiry", inquiryId, IP);
    }

    @Test
    @DisplayName("이미 답한 문의에는 다시 답할 수 없다")
    void refusesToAnswerTwice() {
        UUID inquiryId = UUID.randomUUID();
        inquiries.store(AdminInquiryFixtures.answered(inquiryId, NOW.minusSeconds(7200), NOW.minusSeconds(3600)));

        assertThatThrownBy(() -> answerInquiry.answer(adminId, inquiryId, "다시 답합니다", IP))
                .isInstanceOf(InquiryAlreadyAnsweredException.class);
    }

    /** 먼저 나간 답이 그대로 남아야 한다. 거절한 요청이 값을 바꿨다면 거절한 뜻이 없다. */
    @Test
    void leavesTheFirstAnswerUntouched() {
        UUID inquiryId = UUID.randomUUID();
        inquiries.store(AdminInquiryFixtures.answered(inquiryId, NOW.minusSeconds(7200), NOW.minusSeconds(3600)));

        assertThatThrownBy(() -> answerInquiry.answer(adminId, inquiryId, "다시 답합니다", IP))
                .isInstanceOf(InquiryAlreadyAnsweredException.class);

        assertThat(inquiries.findDetail(inquiryId).orElseThrow().answer()).isEqualTo("앱을 최신으로 올려 주세요");
    }

    /** 거절한 요청은 기록에 남기지 않는다. 남기면 답한 적 없는 관리자가 답한 것으로 읽힌다. */
    @Test
    void doesNotRecordARefusedAnswer() {
        UUID inquiryId = UUID.randomUUID();
        inquiries.store(AdminInquiryFixtures.answered(inquiryId, NOW.minusSeconds(7200), NOW.minusSeconds(3600)));

        assertThatThrownBy(() -> answerInquiry.answer(adminId, inquiryId, "다시 답합니다", IP))
                .isInstanceOf(InquiryAlreadyAnsweredException.class);

        assertThat(logs.appended()).isEmpty();
    }

    /**
     * <b>읽고 쓰는 사이</b>에 다른 관리자가 먼저 답한 경우. 미리 읽어 본 것만으로는 막을 수 없고,
     * 조건을 쓰기에 붙여 둔 덕분에 여기서 걸린다 — 걸리지 않으면 먼저 나간 답이 조용히 덮인다.
     */
    @Test
    @DisplayName("읽은 뒤에 다른 관리자가 먼저 답해도 덮어쓰지 않는다")
    void losesTheRaceInsteadOfOverwriting() {
        UUID inquiryId = UUID.randomUUID();
        inquiries.store(AdminInquiryFixtures.received(inquiryId, NOW));
        inquiries.answeredByAnotherAdminMidway();

        assertThatThrownBy(() -> answerInquiry.answer(adminId, inquiryId, "제가 답하겠습니다", IP))
                .isInstanceOf(InquiryAlreadyAnsweredException.class);
        assertThat(logs.appended()).isEmpty();
    }

    @Test
    @DisplayName("없는 문의에는 답할 수 없다")
    void refusesToAnswerAnInquiryThatIsNotThere() {
        assertThatThrownBy(() -> answerInquiry.answer(adminId, UUID.randomUUID(), "답합니다", IP))
                .isInstanceOf(AdminInquiryNotFoundException.class);
        assertThat(logs.appended()).isEmpty();
    }

    private record Notice(UUID userId, UUID inquiryId, String title) {}
}
