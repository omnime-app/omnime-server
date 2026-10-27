package com.jaeychoi.omnime.domain.inquiry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.support.common.PageRequest;

/** 한 페이지는 기본 20, 많아야 50이다. 0 이하는 틀린 요청이다. */
class ListMyInquiriesTest {

    private final InMemoryInquiryInbox inbox = new InMemoryInquiryInbox();
    private final ListMyInquiries listMyInquiries = new ListMyInquiries(inbox);

    @Test
    void asksForTwentyWhenTheLimitIsLeftOut() {
        listMyInquiries.list(UUID.randomUUID(), null, null);

        assertThat(inbox.requestedLimits()).containsExactly(20);
    }

    @Test
    void capsTheLimitAtFifty() {
        listMyInquiries.list(UUID.randomUUID(), null, 500);

        assertThat(inbox.requestedLimits()).containsExactly(50);
    }

    @Test
    void passesAReasonableLimitThrough() {
        listMyInquiries.list(UUID.randomUUID(), null, 7);

        assertThat(inbox.requestedLimits()).containsExactly(7);
    }

    @Test
    void refusesALimitBelowOne() {
        assertThatThrownBy(() -> listMyInquiries.list(UUID.randomUUID(), null, 0))
                .isInstanceOf(PageRequest.InvalidPageRequestException.class);
    }
}
