package com.jaeychoi.omnime.domain.inquiry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/** 답이 온 문의를 열면 읽은 것이고, 답이 오기 전에 연 것은 읽은 것이 아니다. 남의 문의는 없는 것과 같다. */
class GetMyInquiryTest {

    private static final Instant NOW = Instant.parse("2026-10-28T09:00:00Z");

    private final InMemoryInquiryInbox inbox = new InMemoryInquiryInbox();
    private final GetMyInquiry getMyInquiry = new GetMyInquiry(inbox, Clock.fixed(NOW, ZoneOffset.UTC));
    private final CountUnreadInquiryAnswers unread = new CountUnreadInquiryAnswers(inbox);
    private final UUID me = UUID.randomUUID();

    @Test
    void openingAnAnsweredInquiryMarksTheAnswerSeen() {
        InquiryDetail answered = answered(UUID.randomUUID());
        inbox.store(me, answered);
        assertThat(unread.count(me)).isEqualTo(1);

        InquiryDetail opened = getMyInquiry.open(me, answered.id());

        assertThat(opened.answer()).isEqualTo("업데이트해 주세요");
        assertThat(inbox.seenMarks()).containsExactly(answered.id());
        assertThat(unread.count(me)).isZero();
    }

    @Test
    void openingAnUnansweredInquiryDoesNotCountAsReadingTheLaterAnswer() {
        InquiryDetail received = received(UUID.randomUUID());
        inbox.store(me, received);

        getMyInquiry.open(me, received.id());

        assertThat(inbox.seenMarks()).isEmpty();
    }

    @Test
    void openingAnAlreadySeenAnswerDoesNotWriteAgain() {
        InquiryDetail answered = answered(UUID.randomUUID());
        inbox.store(me, answered);
        getMyInquiry.open(me, answered.id());

        getMyInquiry.open(me, answered.id());

        assertThat(inbox.seenMarks()).containsExactly(answered.id());
    }

    @Test
    void someoneElsesInquiryIsNotFoundAndStaysUnread() {
        UUID other = UUID.randomUUID();
        InquiryDetail theirs = answered(UUID.randomUUID());
        inbox.store(other, theirs);

        assertThatThrownBy(() -> getMyInquiry.open(me, theirs.id())).isInstanceOf(InquiryNotFoundException.class);
        assertThat(inbox.seenMarks()).isEmpty();
        assertThat(unread.count(other)).isEqualTo(1);
    }

    @Test
    void aMissingInquiryIsNotFound() {
        assertThatThrownBy(() -> getMyInquiry.open(me, UUID.randomUUID())).isInstanceOf(InquiryNotFoundException.class);
    }

    private static InquiryDetail received(UUID id) {
        return new InquiryDetail(
                id, InquiryCategory.BUG, "동기화가 멈춰요", "어제부터요", InquiryStatus.RECEIVED, NOW, null, null, null);
    }

    private static InquiryDetail answered(UUID id) {
        return new InquiryDetail(
                id,
                InquiryCategory.BUG,
                "동기화가 멈춰요",
                "어제부터요",
                InquiryStatus.ANSWERED,
                NOW.minusSeconds(7200),
                "업데이트해 주세요",
                NOW.minusSeconds(3600),
                null);
    }
}
