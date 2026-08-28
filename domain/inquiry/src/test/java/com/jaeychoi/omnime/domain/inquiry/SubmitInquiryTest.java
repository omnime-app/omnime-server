package com.jaeychoi.omnime.domain.inquiry;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class SubmitInquiryTest {

    private final List<Inquiry> saved = new ArrayList<>();
    private final SubmitInquiry submitInquiry = new SubmitInquiry(inquiry -> {
        saved.add(inquiry);
        return inquiry;
    });

    @Test
    void receivesTheInquiryWithAGeneratedIdAndReceivedStatus() {
        UUID userId = UUID.randomUUID();

        Inquiry inquiry = submitInquiry.submit(userId, InquiryCategory.BUG, "제목", "내용", "me@example.com");

        assertThat(inquiry.id()).isNotNull();
        assertThat(inquiry.userId()).isEqualTo(userId);
        assertThat(inquiry.category()).isEqualTo(InquiryCategory.BUG);
        assertThat(inquiry.title()).isEqualTo("제목");
        assertThat(inquiry.content()).isEqualTo("내용");
        assertThat(inquiry.contactEmail()).isEqualTo("me@example.com");
        assertThat(inquiry.status()).isEqualTo(InquiryStatus.RECEIVED);
        assertThat(saved).containsExactly(inquiry);
    }

    @Test
    void allowsSubmittingWithoutAContactEmail() {
        Inquiry inquiry = submitInquiry.submit(UUID.randomUUID(), InquiryCategory.ETC, "제목", "내용", null);

        assertThat(inquiry.contactEmail()).isNull();
        assertThat(inquiry.status()).isEqualTo(InquiryStatus.RECEIVED);
    }

    @Test
    void generatesADifferentIdForEachSubmission() {
        UUID userId = UUID.randomUUID();

        Inquiry first = submitInquiry.submit(userId, InquiryCategory.ETC, "제목1", "내용1", null);
        Inquiry second = submitInquiry.submit(userId, InquiryCategory.ETC, "제목2", "내용2", null);

        assertThat(first.id()).isNotEqualTo(second.id());
    }
}
