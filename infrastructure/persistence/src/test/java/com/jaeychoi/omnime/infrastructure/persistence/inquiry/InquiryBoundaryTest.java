package com.jaeychoi.omnime.infrastructure.persistence.inquiry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.inquiry.Inquiry;
import com.jaeychoi.omnime.domain.inquiry.InquiryCategory;
import com.jaeychoi.omnime.domain.inquiry.InquiryRepository;
import com.jaeychoi.omnime.domain.inquiry.InquiryStatus;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;

/**
 * 문의 접수의 <b>길이 경계</b>를 실제 Postgres에 걸어 확인한다. 문의 본문은 사용자가 직접 적어 보내는
 * 값이라 컬럼이 정한 상한에 실제로 닿는다 — 상한을 넘긴 요청이 여기까지 내려오면 접수는 500으로
 * 끝나고, 사용자는 방금 쓴 글을 잃는다.
 *
 * <p>길이를 세는 단위도 함께 고정한다. {@code VARCHAR(200)}은 바이트도 Java의 {@code char}도 아닌
 * <b>문자</b>를 센다. 한글과 이모지가 섞인 제목에서 이 셋은 서로 다른 값이고, 어느 것으로 세느냐에
 * 따라 막는 자리와 막히는 자리가 어긋난다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class InquiryBoundaryTest {

    /** {@code title VARCHAR(200)}. */
    private static final int TITLE_COLUMN_LIMIT = 200;

    /** {@code contact_email VARCHAR(320)}. 이메일 주소의 최대 길이(64+1+255)에 맞춘 값이다. */
    private static final int EMAIL_COLUMN_LIMIT = 320;

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(PostgresImage.NAME);

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.flyway.enabled", () -> true);
        registry.add("spring.flyway.locations", MigrationLocations::property);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    @Autowired
    private InquiryJpaRepository inquiryJpaRepository;

    @Autowired
    private EntityManager entityManager;

    private InquiryRepository inquiries;
    private UUID userId;

    @BeforeEach
    void setUp() {
        inquiries = new JpaInquiryRepository(inquiryJpaRepository);
        userId = insertUser();
    }

    /** 답변받을 주소는 선택이다. 없으면 가입 이메일로 답한다 — 비어 있는 것이 정상이다. */
    @Test
    void storesAnInquiryWithoutAContactEmail() {
        Inquiry received = inquiries.save(inquiry("제목", "본문", null));

        assertThat(received)
                .extracting(Inquiry::contactEmail, Inquiry::status)
                .containsExactly(null, InquiryStatus.RECEIVED);
    }

    /** 컬럼이 받아 주는 가장 긴 제목. 한 글자 차이로 접수가 깨지는 자리라 양끝을 모두 고정한다. */
    @Test
    void storesATitleOfExactlyTheColumnLimit() {
        String longest = "가".repeat(TITLE_COLUMN_LIMIT);

        assertThat(inquiries.save(inquiry(longest, "본문", null)).title()).isEqualTo(longest);
    }

    /** 한 글자만 넘어도 거절된다. 잘라 넣으면 사용자가 쓴 글이 조용히 사라진다. */
    @Test
    void rejectsATitleOneCharacterOverTheColumnLimit() {
        String tooLong = "가".repeat(TITLE_COLUMN_LIMIT + 1);

        assertThatThrownBy(() -> inquiries.save(inquiry(tooLong, "본문", null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /**
     * {@code VARCHAR(200)}이 세는 것은 Java의 {@code char}가 아니라 문자다. 이모지는 {@code char}
     * 둘로 적히므로 Java 길이로 세면 400이지만 컬럼에는 200으로 들어간다 — 두 셈이 갈리는 자리다.
     */
    @Test
    void countsCharactersNotJavaCharsAgainstTheTitleLimit() {
        String emojiTitle = "🙂".repeat(TITLE_COLUMN_LIMIT);

        assertThat(emojiTitle).hasSize(TITLE_COLUMN_LIMIT * 2);
        assertThat(inquiries.save(inquiry(emojiTitle, "본문", null)).title()).isEqualTo(emojiTitle);
    }

    /** 이메일 주소의 상한. 실제로 이만큼 긴 주소는 드물지만 컬럼이 받아 준다는 것은 정해져 있어야 한다. */
    @Test
    void storesAContactEmailOfExactlyTheColumnLimit() {
        String longest = "a".repeat(EMAIL_COLUMN_LIMIT - "@example.com".length()) + "@example.com";

        assertThat(inquiries.save(inquiry("제목", "본문", longest)).contactEmail()).isEqualTo(longest);
    }

    /** 한 글자만 넘으면 거절된다. */
    @Test
    void rejectsAContactEmailOneCharacterOverTheColumnLimit() {
        String tooLong = "a".repeat(EMAIL_COLUMN_LIMIT + 1 - "@example.com".length()) + "@example.com";

        assertThatThrownBy(() -> inquiries.save(inquiry("제목", "본문", tooLong)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /** 길이의 하한은 이 계층이 막지 않는다. 빈 제목·빈 본문도 컬럼은 받는다 — 막는 자리는 요청 검증이다. */
    @Test
    void storesAnEmptyTitleAndContentBecauseTheFloorIsNotGuardedHere() {
        Inquiry received = inquiries.save(inquiry("", "", null));

        assertThat(received).extracting(Inquiry::title, Inquiry::content).containsExactly("", "");
    }

    /** 없는 계정의 문의는 접수되지 않는다. 주인 없는 문의는 답할 곳이 없다. */
    @Test
    void rejectsAnInquiryFromAnAccountThatIsNotThere() {
        Inquiry orphan = Inquiry.receive(UUID.randomUUID(), InquiryCategory.ETC, "제목", "본문", null);

        assertThatThrownBy(() -> inquiries.save(orphan)).isInstanceOf(DataIntegrityViolationException.class);
    }

    /** 계정이 사라지면 문의도 사라진다. 문의 본문에는 사용자가 적은 개인정보가 들어 있다. */
    @Test
    void deletesTheInquiryAlongWithTheAccount() {
        inquiries.save(inquiry("제목", "본문", null));

        entityManager
                .createNativeQuery("DELETE FROM users WHERE id = :id")
                .setParameter("id", userId)
                .executeUpdate();

        assertThat(inquiryRowsOf(userId)).isZero();
    }

    /**
     * 본문에 NUL 문자가 섞이면 저장이 거절된다({@code invalid byte sequence for encoding "UTF8": 0x00}).
     * {@code text}는 길이 제한이 없지만 NUL은 담지 못하고, 사용자가 붙여 넣은 값에는 섞여 들어올 수
     * 있다 — 길이만 검사하는 요청 검증은 이것을 잡지 못한다.
     */
    @Test
    void rejectsContentThatCarriesANulCharacter() {
        assertThatThrownBy(() -> inquiries.save(inquiry("제목", "본문\0끝", null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private Inquiry inquiry(String title, String content, String contactEmail) {
        return Inquiry.receive(userId, InquiryCategory.ETC, title, content, contactEmail);
    }

    private long inquiryRowsOf(UUID ownerId) {
        return ((Number) entityManager
                        .createNativeQuery("SELECT count(*) FROM inquiries WHERE user_id = :id")
                        .setParameter("id", ownerId)
                        .getSingleResult())
                .longValue();
    }

    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery("INSERT INTO users (id, nickname, timezone) VALUES (:id, :nickname, :timezone)")
                .setParameter("id", id)
                .setParameter("nickname", "재영-" + id)
                .setParameter("timezone", "Asia/Seoul")
                .executeUpdate();
        return id;
    }
}
