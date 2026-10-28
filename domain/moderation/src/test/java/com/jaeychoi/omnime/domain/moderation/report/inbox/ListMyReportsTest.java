package com.jaeychoi.omnime.domain.moderation.report.inbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.support.common.PageRequest;

/** 한 페이지의 크기는 문의함과 같다 — 기본 20, 최대 50, 1보다 작으면 틀린 요청. */
class ListMyReportsTest {

    private final InMemoryReportInbox inbox = new InMemoryReportInbox();
    private final ListMyReports listMyReports = new ListMyReports(inbox);
    private final UUID me = UUID.randomUUID();

    @Test
    void capsThePageSize() {
        listMyReports.list(me, null, null);
        listMyReports.list(me, null, 5);
        listMyReports.list(me, null, 500);

        assertThat(inbox.requestedLimits()).containsExactly(20, 5, 50);
    }

    @Test
    void aLimitBelowOneIsRejected() {
        assertThatThrownBy(() -> listMyReports.list(me, null, 0))
                .isInstanceOf(PageRequest.InvalidPageRequestException.class);
    }
}
