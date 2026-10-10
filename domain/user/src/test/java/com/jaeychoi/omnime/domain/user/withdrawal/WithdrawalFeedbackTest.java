package com.jaeychoi.omnime.domain.user.withdrawal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** 탈퇴 사유의 글 규칙 — OTHER만 받고, 걷은 뒤 200자까지, 비면 없는 것. */
class WithdrawalFeedbackTest {

    @Test
    void otherWithoutDetailIsAccepted() {
        assertThat(WithdrawalFeedback.of(WithdrawalReason.OTHER, null).detail()).isNull();
        assertThat(WithdrawalFeedback.of(WithdrawalReason.OTHER, "   ").detail())
                .as("공백만 있으면 없는 것")
                .isNull();
    }

    @Test
    void otherKeepsTheTrimmedDetail() {
        assertThat(WithdrawalFeedback.of(WithdrawalReason.OTHER, "  알림이 너무 많아요 \n")
                        .detail())
                .isEqualTo("알림이 너무 많아요");
    }

    @Test
    void detailIsDroppedForEveryOtherReason() {
        for (WithdrawalReason reason : WithdrawalReason.values()) {
            if (reason == WithdrawalReason.OTHER) {
                continue;
            }
            assertThat(WithdrawalFeedback.of(reason, "남지 않아야 할 글".repeat(30)).detail())
                    .as("%s는 글을 버리고, 길어도 막지 않는다", reason)
                    .isNull();
        }
    }

    @Test
    void detailIsLimitedTo200CharactersAfterTrimming() {
        String exactly200 = "가".repeat(200);

        assertThat(WithdrawalFeedback.of(WithdrawalReason.OTHER, "  " + exactly200 + "  ")
                        .detail())
                .isEqualTo(exactly200);
        assertThatThrownBy(() -> WithdrawalFeedback.of(WithdrawalReason.OTHER, exactly200 + "가"))
                .isInstanceOf(InvalidWithdrawalFeedbackException.class);
    }

    @Test
    void aReasonIsRequired() {
        assertThatThrownBy(() -> WithdrawalFeedback.of(null, "글"))
                .isInstanceOf(InvalidWithdrawalFeedbackException.class);
    }
}
