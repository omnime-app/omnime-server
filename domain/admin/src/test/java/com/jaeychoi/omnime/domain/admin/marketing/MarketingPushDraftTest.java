package com.jaeychoi.omnime.domain.admin.marketing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 규정이 요구하는 머리말·꼬리말과 입력 상한. 빠지면 그 한 통이 위반이다. */
class MarketingPushDraftTest {

    @Test
    @DisplayName("제목 앞에 (광고)를, 본문 끝에 수신거부 방법을 붙인다")
    void addsTheAdPrefixAndTheOptOutNotice() {
        MarketingPushDraft draft = new MarketingPushDraft("10월 새 테마가 나왔어요", "가을 테마 세 가지를 골라 보세요.");

        assertThat(draft.finalTitle()).isEqualTo("(광고) 10월 새 테마가 나왔어요");
        assertThat(draft.finalBody()).isEqualTo("가을 테마 세 가지를 골라 보세요.\n수신거부: 설정 › 알림");
    }

    @Test
    @DisplayName("상한은 입력한 부분에만 건다 — 제목 40자, 본문 120자는 통과한다")
    void appliesTheLimitsToWhatTheOperatorTyped() {
        MarketingPushDraft draft = new MarketingPushDraft("가".repeat(40), "나".repeat(120));

        assertThat(draft.finalTitle()).hasSize(40 + MarketingPushDraft.AD_PREFIX.length());
    }

    @Test
    @DisplayName("제목 41자, 본문 121자는 코드와 함께 거절한다")
    void rejectsTooLongTitleOrBodyWithACode() {
        assertThatThrownBy(() -> new MarketingPushDraft("가".repeat(41), "본문"))
                .isInstanceOfSatisfying(InvalidMarketingPushException.class, e -> assertThat(e.code())
                        .isEqualTo("TITLE_TOO_LONG"));
        assertThatThrownBy(() -> new MarketingPushDraft("제목", "나".repeat(121)))
                .isInstanceOfSatisfying(InvalidMarketingPushException.class, e -> assertThat(e.code())
                        .isEqualTo("BODY_TOO_LONG"));
    }

    @Test
    @DisplayName("비었거나 공백뿐인 제목·본문은 거절한다")
    void rejectsBlankTitleOrBody() {
        assertThatThrownBy(() -> new MarketingPushDraft("   ", "본문"))
                .isInstanceOfSatisfying(InvalidMarketingPushException.class, e -> assertThat(e.code())
                        .isEqualTo("TITLE_BLANK"));
        assertThatThrownBy(() -> new MarketingPushDraft("제목", null))
                .isInstanceOfSatisfying(InvalidMarketingPushException.class, e -> assertThat(e.code())
                        .isEqualTo("BODY_BLANK"));
    }

    /** 화면이 허락한 문구를 서버가 튕기지 않는다. 이모지 하나는 한 글자다. */
    @Test
    @DisplayName("글자는 코드 포인트로 센다")
    void countsCodePoints() {
        assertThat(new MarketingPushDraft("🎉".repeat(40), "본문").title()).isEqualTo("🎉".repeat(40));
    }

    @Test
    @DisplayName("앞뒤 공백은 걷어 내고 저장한다")
    void stripsSurroundingWhitespace() {
        assertThat(new MarketingPushDraft("  제목  ", "\n본문 ").finalTitle()).isEqualTo("(광고) 제목");
    }
}
