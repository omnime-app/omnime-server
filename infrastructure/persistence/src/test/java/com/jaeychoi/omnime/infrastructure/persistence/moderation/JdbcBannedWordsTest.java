package com.jaeychoi.omnime.infrastructure.persistence.moderation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.moderation.word.BannedWord;
import com.jaeychoi.omnime.domain.moderation.word.BannedWordCategory;
import com.jaeychoi.omnime.domain.moderation.word.ContentFilter;
import com.jaeychoi.omnime.domain.moderation.word.NormalizedText;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.support.common.PageRequest;

/** 금칙어 표 — 기본 낱말이 정리된 모양으로 심겼는지, 넣기·되살리기·빼기가 한 줄을 지키는지. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class JdbcBannedWordsTest {

    private static final Instant NOW = Instant.parse("2026-10-08T00:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private JdbcBannedWords words;

    @BeforeEach
    void setUp() {
        words = new JdbcBannedWords(new NamedParameterJdbcTemplate(jdbc));
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM banned_words WHERE created_by IS NOT NULL");
        jdbc.update("UPDATE banned_words SET disabled_at = NULL");
    }

    @Test
    void seedsAreStoredInTheComparedShape() {
        assertThat(words.activeWords())
                .contains("시발", "ㅅㅂ", "fuck", "바카라")
                .allSatisfy(word -> assertThat(NormalizedText.of(word).value()).isEqualTo(word));
    }

    /**
     * 심어 둔 낱말 전부로 거른다 — 띄어 쓴 평범한 글이 낱말 경계를 넘어 걸리지 않는지, 띄어쓰기·문장부호로 피한 것은 걸리는지. 한 낱말 안에
     * 숨은 것은 평범한 말이어도 걸린다("시발점", "Scunthorpe") — 붙여 쓴 욕("개시발", "bullshit")과 가를 길이 없어서 그렇게 두었다.
     */
    @Test
    void theSeededListPassesOrdinaryTextAndCatchesSpacedOutEvasions() {
        ContentFilter filter = new ContentFilter(words, Duration.ofMinutes(5), Clock.systemUTC());

        assertThat(List.of(
                        "오후 5시 발표",
                        "18시 발대식",
                        "10시 벌초 가요",
                        "한강 간식 파티",
                        "남한강 간이역 산책",
                        "조개 새우 파티",
                        "놀이야 동네 한바퀴",
                        "프로젝트 존 나들이",
                        "힐링 맘 충전 데이",
                        "빈 병 신고하기",
                        "세 시 발레 수업",
                        "this hit list",
                        "his hitting practice",
                        "Assessment day",
                        "class reunion",
                        "Weekly Sync",
                        "ＡＢＣ 모임",
                        "🎉 생일 파티 🎉",
                        "18시"))
                .allSatisfy(text -> assertThat(filter.allows(text)).as(text).isTrue());
        assertThat(List.of(
                        "시 발",
                        "시.발",
                        "ㅅ ㅂ",
                        "s.h.i.t",
                        "S H I T",
                        "F.U.C.K the plan",
                        "개 새 끼",
                        "개새끼야",
                        "total bullshit",
                        "fucking",
                        "ＦＵＣＫ",
                        "시🔥발",
                        "주말 시 . 발 모임",
                        "바카라 하실 분",
                        "시발점",
                        "Scunthorpe"))
                .allSatisfy(text -> assertThat(filter.allows(text)).as(text).isFalse());
    }

    @Test
    void addingAnActiveWordAgainIsSkippedButADisabledOneIsRevived() {
        UUID admin = UUID.randomUUID();
        BannedWord added =
                words.add("테스트낱말", BannedWordCategory.OTHER, admin, NOW).orElseThrow();

        assertThat(words.add("테스트낱말", BannedWordCategory.SPAM, admin, NOW)).isEmpty();
        assertThat(words.disable(added.id(), NOW)).isTrue();
        assertThat(words.disable(added.id(), NOW)).isFalse();
        assertThat(words.activeWords()).doesNotContain("테스트낱말");

        Optional<BannedWord> revived = words.add("테스트낱말", BannedWordCategory.SPAM, admin, NOW.plusSeconds(60));

        assertThat(revived).get().satisfies(row -> {
            assertThat(row.id()).isEqualTo(added.id());
            assertThat(row.category()).isEqualTo(BannedWordCategory.SPAM);
            assertThat(row.active()).isTrue();
        });
    }

    @Test
    void listFiltersByPartOfTheWordAndCategory() {
        assertThat(words.list("발", null, new PageRequest(0, 50)).content())
                .extracting(BannedWord::word)
                .contains("시발", "씨발");
        assertThat(words.list(null, BannedWordCategory.SPAM, new PageRequest(0, 50))
                        .content())
                .extracting(BannedWord::category)
                .containsOnly(BannedWordCategory.SPAM);
    }
}
