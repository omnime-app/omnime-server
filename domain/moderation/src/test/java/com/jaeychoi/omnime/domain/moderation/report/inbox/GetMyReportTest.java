package com.jaeychoi.omnime.domain.moderation.report.inbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.moderation.report.ReportReason;
import com.jaeychoi.omnime.domain.moderation.report.ReportTargetType;

/** 내 신고를 열면 읽은 것이고, 남의 신고는 없는 신고와 같은 예외다 — 열어 봐도 주인의 읽음은 그대로다. */
class GetMyReportTest {

    private static final Instant NOW = Instant.parse("2026-10-28T09:00:00Z");

    private final InMemoryReportInbox inbox = new InMemoryReportInbox();
    private final GetMyReport getMyReport = new GetMyReport(inbox, Clock.fixed(NOW, ZoneOffset.UTC));
    private final CountUnreadReports unread = new CountUnreadReports(inbox);
    private final UUID me = UUID.randomUUID();

    @Test
    void openingMyReportMarksItSeen() {
        MyReportDetail answered = answered(UUID.randomUUID());
        inbox.store(me, answered);
        assertThat(unread.count(me)).isEqualTo(1);

        MyReportDetail opened = getMyReport.open(me, answered.id());

        assertThat(opened.answer()).isEqualTo("확인했어요");
        assertThat(opened.notes()).extracting(ReportNote::body).containsExactly("확인하고 있어요");
        assertThat(inbox.seenAt(answered.id())).contains(NOW);
        assertThat(unread.count(me)).isZero();
    }

    @Test
    void someoneElsesReportIsNotFoundLikeAMissingOneAndStaysUnread() {
        UUID other = UUID.randomUUID();
        MyReportDetail theirs = answered(UUID.randomUUID());
        inbox.store(other, theirs);

        assertThatThrownBy(() -> getMyReport.open(me, theirs.id()))
                .isInstanceOf(ReportNotFoundException.class)
                .hasMessage("Report not found: " + theirs.id());
        UUID missing = UUID.randomUUID();
        assertThatThrownBy(() -> getMyReport.open(me, missing))
                .isInstanceOf(ReportNotFoundException.class)
                .hasMessage("Report not found: " + missing);
        assertThat(inbox.seenAt(theirs.id())).isEmpty();
        assertThat(unread.count(other)).isEqualTo(1);
    }

    private static MyReportDetail answered(UUID id) {
        return new MyReportDetail(
                id,
                ReportTargetType.USER,
                ReportReason.HARASSMENT,
                MyReportStatus.ANSWERED,
                NOW.minusSeconds(7200),
                NOW.minusSeconds(3600),
                List.of(new ReportNote("확인하고 있어요", NOW.minusSeconds(5000))),
                "확인했어요");
    }
}
