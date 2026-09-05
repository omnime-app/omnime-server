package com.jaeychoi.omnime.infrastructure.persistence.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.admin.inquiry.AdminInquiryDetail;
import com.jaeychoi.omnime.domain.admin.inquiry.AdminInquiryRepository;
import com.jaeychoi.omnime.domain.admin.inquiry.AdminInquirySummary;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.support.common.CursorPage;

/**
 * 콘솔의 문의 조회와 답변 쓰기를 <b>실제 Postgres에</b> 걸어 본다. 손으로 쓴 SQL이라 JPA가 검증해
 * 주지 않고, 컬럼 이름 하나가 틀리면 컴파일은 통과하고 운영에서 화면을 열 때 처음 터진다.
 *
 * <p>여기서 못 박는 것은 셋이다 — <b>연락처가 가려져 나가는 것</b>, <b>답변이 한 번만 먹히는 것</b>,
 * 그리고 <b>상태와 답변이 어긋난 행이 표에 들어가지 못하는 것</b>. 앞의 둘은 애플리케이션이
 * 지키지만, 마지막 하나를 표가 함께 지켜야 그 경로를 거치지 않고 들어온 값도 막힌다.
 */
@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class AdminInquiryBoundaryTest {

    private static final Instant NOW = Instant.parse("2026-09-05T09:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private AdminInquiryRepository inquiries;
    private UUID userId;
    private UUID adminId;
    private String nickname;

    @BeforeEach
    void setUp() {
        inquiries = new JdbcAdminInquiryRepository(jdbc);
        jdbc.update("DELETE FROM inquiries");
        jdbc.update("DELETE FROM users");
        jdbc.update("DELETE FROM admins");
        nickname = "재영-" + UUID.randomUUID().toString().substring(0, 8);
        userId = insertUser(nickname);
        adminId = insertAdmin("operator@omnime.test");
    }

    /**
     * <b>연락처는 저장소가 가려서 내보낸다.</b> 원문이 이 어댑터 밖으로 나가면 위쪽 어디서든 흘릴 수
     * 있고, 그러면 열람 기록이 아무것도 증명하지 못한다.
     */
    @Test
    @DisplayName("상세의 연락처는 가려져 나온다")
    void masksTheContactEmail() {
        UUID inquiryId = insertInquiry("로그인이 안 됩니다", "튕깁니다", "jaeychoi@gmail.com", NOW);

        assertThat(inquiries.findDetail(inquiryId).orElseThrow().contactEmail()).isEqualTo("ja****@gmail.com");
    }

    /** 연락처는 선택이다. 없으면 가릴 것도 없으므로 빈 값 그대로 둔다. */
    @Test
    void leavesAnAbsentContactEmailAbsent() {
        UUID inquiryId = insertInquiry("제목", "본문", null, NOW);

        assertThat(inquiries.findDetail(inquiryId).orElseThrow().contactEmail()).isNull();
    }

    /**
     * <b>목록 질의가 본문을 읽지 않는다.</b> 감추는 자리가 응답 조립이 아니라 질의 자체라는 것을
     * 여기서 못 박는다 — 읽어 오지 않으면 위쪽에서 실수로 흘릴 자리가 없다.
     */
    @Test
    @DisplayName("목록에는 본문을 실을 자리가 없다")
    void theListCarriesNoContent() {
        insertInquiry("제목", "아무에게도 보이면 안 되는 본문", "jaeychoi@gmail.com", NOW);

        List<AdminInquirySummary> content = inquiries.findPage(null, null, 10).content();

        assertThat(content)
                .singleElement()
                .extracting(AdminInquirySummary::userNickname)
                .isEqualTo(nickname);
        assertThat(AdminInquirySummary.class.getRecordComponents())
                .extracting(java.lang.reflect.RecordComponent::getName)
                .doesNotContain("content", "contactEmail");
    }

    @Test
    void narrowsToOneStatus() {
        insertInquiry("미답변", "본문", null, NOW);
        UUID answered = insertInquiry("답변 완료", "본문", null, NOW.minus(1, ChronoUnit.HOURS));
        inquiries.answerIfUnanswered(answered, "답합니다", adminId, NOW);

        assertThat(inquiries.findPage("RECEIVED", null, 10).content())
                .singleElement()
                .extracting(AdminInquirySummary::title)
                .isEqualTo("미답변");
        assertThat(inquiries.findPage("ANSWERED", null, 10).content())
                .singleElement()
                .extracting(AdminInquirySummary::title)
                .isEqualTo("답변 완료");
    }

    /** 커서가 (created_at, id)라 같은 순간에 들어온 두 건도 서로를 건너뛰지 않는다. */
    @Test
    @DisplayName("커서로 넘긴 다음 장이 앞 장과 겹치지도 빠뜨리지도 않는다")
    void pagesWithoutOverlapOrGaps() {
        for (int index = 0; index < 5; index++) {
            insertInquiry("문의 " + index, "본문", null, NOW);
        }

        CursorPage<AdminInquirySummary> first = inquiries.findPage(null, null, 2);
        CursorPage<AdminInquirySummary> second = inquiries.findPage(null, first.nextCursor(), 2);
        CursorPage<AdminInquirySummary> third = inquiries.findPage(null, second.nextCursor(), 2);

        assertThat(first.hasNext()).isTrue();
        assertThat(third.hasNext()).isFalse();
        assertThat(idsOf(List.of(first, second, third))).hasSize(5).doesNotHaveDuplicates();
    }

    /** 읽을 수 없는 커서는 없는 것으로 본다. 첫 페이지가 나갈 뿐이라 오류로 세울 이유가 없다. */
    @Test
    void treatsAnUnreadableCursorAsTheFirstPage() {
        insertInquiry("제목", "본문", null, NOW);

        assertThat(inquiries.findPage(null, "not-a-cursor", 10).content()).hasSize(1);
    }

    /**
     * <b>답변은 한 번만 먹힌다.</b> 조건이 쓰기 자체에 붙어 있으므로, 두 관리자가 같은 순간에 답해도
     * 나중 것이 먼저 것을 덮지 않는다.
     */
    @Test
    @DisplayName("두 번째 답변은 아무 행도 바꾸지 못한다")
    void answersOnlyOnce() {
        UUID inquiryId = insertInquiry("제목", "본문", null, NOW);
        UUID another = insertAdmin("owner@omnime.test");

        assertThat(inquiries.answerIfUnanswered(inquiryId, "먼저 답합니다", adminId, NOW))
                .isTrue();
        assertThat(inquiries.answerIfUnanswered(inquiryId, "나중에 답합니다", another, NOW.plusSeconds(60)))
                .isFalse();

        AdminInquiryDetail detail = inquiries.findDetail(inquiryId).orElseThrow();
        assertThat(detail)
                .extracting(AdminInquiryDetail::answer, AdminInquiryDetail::status, AdminInquiryDetail::answeredByEmail)
                .containsExactly("먼저 답합니다", "ANSWERED", "operator@omnime.test");
    }

    /** 답변자 이메일은 가리지 않는다. 관리자끼리 서로를 알아보라고 있는 값이라 가리면 뜻이 없다. */
    @Test
    void doesNotMaskTheAnswererEmail() {
        UUID inquiryId = insertInquiry("제목", "본문", null, NOW);
        inquiries.answerIfUnanswered(inquiryId, "답합니다", adminId, NOW);

        assertThat(inquiries.findDetail(inquiryId).orElseThrow().answeredByEmail())
                .isEqualTo("operator@omnime.test");
    }

    /** 아직 답하지 않은 문의가 대부분이다. 답변자를 안쪽 조인으로 묶으면 그것들이 통째로 사라진다. */
    @Test
    void findsAnUnansweredInquiryEvenThoughNobodyAnsweredIt() {
        UUID inquiryId = insertInquiry("제목", "본문", null, NOW);

        assertThat(inquiries.findDetail(inquiryId).orElseThrow())
                .extracting(
                        AdminInquiryDetail::answer, AdminInquiryDetail::answeredAt, AdminInquiryDetail::answeredByEmail)
                .containsExactly(null, null, null);
    }

    @Test
    void findsNothingForAnInquiryThatIsNotThere() {
        assertThat(inquiries.findDetail(UUID.randomUUID())).isEmpty();
        assertThat(inquiries.answerIfUnanswered(UUID.randomUUID(), "답합니다", adminId, NOW))
                .isFalse();
    }

    /**
     * <b>상태와 답변이 갈린 행은 표가 받지 않는다.</b> 갈리면 "답변 완료인데 답이 없는" 문의가 화면에
     * 나타나고, 사용자에게는 답을 기다리다 끝난 것으로 보인다. 애플리케이션이 한꺼번에 채우지만,
     * 그 경로를 거치지 않고 들어온 값까지 막는 자리는 표다.
     */
    @Test
    @DisplayName("답 없이 ANSWERED로 세우는 것은 표가 거절한다")
    void refusesAnAnsweredRowWithoutAnAnswer() {
        UUID inquiryId = insertInquiry("제목", "본문", null, NOW);

        assertThatThrownBy(() -> jdbc.update("UPDATE inquiries SET status = 'ANSWERED' WHERE id = ?", inquiryId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /** 반대 방향도 막는다. 답을 적어 두고 상태만 그대로면 콘솔의 "밀린 문의"에 영원히 남는다. */
    @Test
    void refusesAnAnswerLeftOnAReceivedRow() {
        UUID inquiryId = insertInquiry("제목", "본문", null, NOW);

        assertThatThrownBy(() -> jdbc.update("UPDATE inquiries SET answer = '답' WHERE id = ?", inquiryId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private static List<UUID> idsOf(List<CursorPage<AdminInquirySummary>> pages) {
        return pages.stream()
                .flatMap(page -> page.content().stream())
                .map(AdminInquirySummary::id)
                .toList();
    }

    private UUID insertInquiry(String title, String content, String contactEmail, Instant createdAt) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO inquiries (id, user_id, category, title, content, contact_email, status, created_at)
                VALUES (?, ?, 'ACCOUNT', ?, ?, ?, 'RECEIVED', ?)
                """,
                id,
                userId,
                title,
                content,
                contactEmail,
                Timestamp.from(createdAt));
        return id;
    }

    private UUID insertUser(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", id, name);
        return id;
    }

    private UUID insertAdmin(String email) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO admins (id, email, password_hash, role, status) VALUES (?, ?, 'x', 'OPERATOR', 'ACTIVE')",
                id,
                email);
        return id;
    }
}
