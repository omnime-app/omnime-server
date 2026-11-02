package com.jaeychoi.omnime.domain.admin.inbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.support.common.CursorPage;
import com.jaeychoi.omnime.support.common.PageRequest;

class ListInboxTest {

    private static final Instant NOW = Instant.parse("2026-11-02T03:00:00Z");

    private InboxQuery asked;
    private List<InboxItem> rows = List.of();

    private final ListInbox list = new ListInbox(
            query -> {
                asked = query;
                return new CursorPage<>(rows, null, false);
            },
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void opensOnTheOpenCasesLongestWaitingFirst() {
        list.list(null, null, null, null, null);

        assertThat(asked.states()).containsExactly("TRIAGING", "AWAITING", "DECIDING", "INVESTIGATING");
        assertThat(asked.oldestFirst()).isTrue();
        assertThat(asked.limit()).isEqualTo(ListInbox.DEFAULT_PAGE_SIZE);
        assertThat(asked.now()).isEqualTo(NOW);
        assertThat(asked.autoReplyFollowUp()).isEqualTo(ListInbox.AUTO_REPLY_FOLLOW_UP);
    }

    @Test
    void closedCasesComeNewestFirst() {
        list.list(InboxView.CLOSED, null, "INQUIRY", "c", 10);

        assertThat(asked.states()).containsExactly("AUTO_REPLIED", "CONFIRMED", "DISMISSED");
        assertThat(asked.oldestFirst()).isFalse();
        assertThat(asked.kind()).isEqualTo("INQUIRY");
        assertThat(asked.cursor()).isEqualTo("c");
        assertThat(asked.limit()).isEqualTo(10);
    }

    @Test
    void oneStateFollowsTheOrderOfItsViewWhateverViewWasAsked() {
        list.list(InboxView.OPEN, "AUTO_REPLIED", null, null, null);
        assertThat(asked.states()).containsExactly("AUTO_REPLIED");
        assertThat(asked.oldestFirst()).isFalse();

        list.list(InboxView.CLOSED, "AWAITING", null, null, null);
        assertThat(asked.states()).containsExactly("AWAITING");
        assertThat(asked.oldestFirst()).isTrue();
    }

    @Test
    void capsThePageAndRefusesNonsense() {
        list.list(null, null, null, null, 500);
        assertThat(asked.limit()).isEqualTo(ListInbox.MAX_PAGE_SIZE);

        assertThatThrownBy(() -> list.list(null, null, null, null, 0))
                .isInstanceOf(PageRequest.InvalidPageRequestException.class);
        assertThatThrownBy(() -> list.list(null, "LOST", null, null, null))
                .isInstanceOf(PageRequest.InvalidPageRequestException.class);
        assertThatThrownBy(() -> list.list(null, null, "LETTER", null, null))
                .isInstanceOf(PageRequest.InvalidPageRequestException.class);
    }

    @Test
    void waitedIsUntilNowWhileOpenAndUntilClosingOnceClosed() {
        rows = List.of(item(NOW.minusSeconds(600), null), item(NOW.minusSeconds(7_200), NOW.minusSeconds(3_600)));

        List<InboxItem> items = list.list(null, null, null, null, null).content();

        assertThat(items).extracting(InboxItem::waitedSeconds).containsExactly(600L, 3_600L);
    }

    private static InboxItem item(Instant createdAt, Instant closedAt) {
        return new InboxItem(
                UUID.randomUUID(),
                "INQUIRY",
                closedAt == null ? "AWAITING" : "CONFIRMED",
                "BUG",
                UUID.randomUUID(),
                UUID.randomUUID(),
                "BUG",
                null,
                null,
                null,
                null,
                null,
                null,
                InboxItem.OpsPost.POSTED,
                false,
                createdAt,
                createdAt,
                closedAt,
                0);
    }
}
