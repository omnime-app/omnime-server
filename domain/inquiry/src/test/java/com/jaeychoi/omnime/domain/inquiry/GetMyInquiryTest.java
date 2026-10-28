package com.jaeychoi.omnime.domain.inquiry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/** 문의를 열면 그때까지 온 답과 중간 안내를 읽은 것이다 — 답이 오기 전에 열어도 적는다. 남의 문의는 없는 것과 같다. */
class GetMyInquiryTest {

    private static final Instant NOW = Instant.parse("2026-10-28T09:00:00Z");

    private final InMemoryInquiryInbox inbox = new InMemoryInquiryInbox();
    private final GetMyInquiry getMyInquiry = new GetMyInquiry(inbox, Clock.fixed(NOW, ZoneOffset.UTC));
    private final CountUnreadInquiryAnswers unread = new CountUnreadInquiryAnswers(inbox);
    private final UUID me = UUID.randomUUID();

    @Test
    void openingAnAnsweredInquiryMarksItSeen() {
        InquiryDetail answered = answered(UUID.randomUUID());
        inbox.store(me, answered);
        assertThat(unread.count(me)).isEqualTo(1);

        InquiryDetail opened = getMyInquiry.open(me, answered.id());

        assertThat(opened.answer()).isEqualTo("업데이트해 주세요");
        assertThat(inbox.seenAt(answered.id())).contains(NOW);
        assertThat(unread.count(me)).isZero();
    }

    /** 답 전에 연 것도 적는다 — 그때까지 온 중간 안내를 읽은 것이다. 답이 오는 것은 그 뒤라 다시 점이 켜진다. */
    @Test
    void openingAnUnansweredInquiryMarksItSeenToo() {
        InquiryDetail received = received(UUID.randomUUID(), List.of(new InquiryNote("확인 중이에요", NOW.minusSeconds(60))));
        inbox.store(me, received);
        assertThat(unread.count(me)).isEqualTo(1);

        getMyInquiry.open(me, received.id());

        assertThat(inbox.seenMarks()).containsExactly(received.id());
        assertThat(unread.count(me)).isZero();
    }

    @Test
    void everyOpenIsRecorded() {
        InquiryDetail answered = answered(UUID.randomUUID());
        inbox.store(me, answered);

        getMyInquiry.open(me, answered.id());
        getMyInquiry.open(me, answered.id());

        assertThat(inbox.seenMarks()).containsExactly(answered.id(), answered.id());
    }

    @Test
    void theDetailCarriesNotesAndWhetherItWasAnsweredDirectly() {
        InquiryNote note = new InquiryNote("확인 중이에요", NOW.minusSeconds(5000));
        InquiryDetail answered = new InquiryDetail(
                UUID.randomUUID(),
                InquiryCategory.BUG,
                "동기화가 멈춰요",
                "어제부터요",
                InquiryStatus.ANSWERED,
                NOW.minusSeconds(7200),
                "업데이트해 주세요",
                NOW.minusSeconds(3600),
                List.of(note),
                true);
        inbox.store(me, answered);

        InquiryDetail opened = getMyInquiry.open(me, answered.id());

        assertThat(opened.notes()).containsExactly(note);
        assertThat(opened.answeredDirectly()).isTrue();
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

    private static InquiryDetail received(UUID id, List<InquiryNote> notes) {
        return new InquiryDetail(
                id, InquiryCategory.BUG, "동기화가 멈춰요", "어제부터요", InquiryStatus.RECEIVED, NOW, null, null, notes, false);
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
                List.of(),
                false);
    }
}
