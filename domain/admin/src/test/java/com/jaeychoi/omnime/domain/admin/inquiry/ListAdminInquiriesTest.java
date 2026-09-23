package com.jaeychoi.omnime.domain.admin.inquiry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.support.common.PageRequest.InvalidPageRequestException;

/**
 * 목록이 <b>구조적으로</b> 대량 열람을 막는지 본다. 화면이 보낸 값을 그대로 믿으면 페이지 상한도
 * 내보내기를 두지 않은 것도 소용없어진다.
 */
class ListAdminInquiriesTest {

    private static final Instant NOW = Instant.parse("2026-09-05T09:00:00Z");

    private InMemoryAdminInquiryRepository inquiries;
    private ListAdminInquiries listAdminInquiries;

    @BeforeEach
    void setUp() {
        inquiries = new InMemoryAdminInquiryRepository();
        listAdminInquiries = new ListAdminInquiries(inquiries);
    }

    @Test
    @DisplayName("화면이 더 큰 size를 보내도 상한에서 잘린다")
    void capsThePageSize() {
        listAdminInquiries.list(null, null, 500);

        assertThat(inquiries.lastLimit()).isEqualTo(ListAdminInquiries.MAX_PAGE_SIZE);
    }

    /** 0이나 음수는 "정하지 않았다"로 본다. 그대로 내려보내면 아무것도 없는 페이지가 돌아간다. */
    @Test
    void fallsBackToTheDefaultWhenNoSizeIsGiven() {
        listAdminInquiries.list(null, null, null);
        assertThat(inquiries.lastLimit()).isEqualTo(30);
    }

    /** 0 이하는 틀린 요청이다. 다른 목록(공지·일정)과 같게 400으로 알린다. */
    @Test
    void refusesASizeBelowOne() {
        assertThatThrownBy(() -> listAdminInquiries.list(null, null, 0))
                .isInstanceOf(InvalidPageRequestException.class);
    }

    /** 공백만 있는 상태 값은 거르지 않은 것으로 본다. 그러지 않으면 아무것도 맞지 않는 조회가 돈다. */
    @Test
    void treatsABlankStatusAsNoFilter() {
        listAdminInquiries.list("   ", null, null);

        assertThat(inquiries.lastStatus()).isNull();
    }

    /**
     * <b>목록 한 줄에 본문이 없다.</b> 목록을 여는 것만으로 전 문의의 내용이 브라우저에 내려오면
     * 열람 기록이 아무것도 증명하지 못한다 — 그래서 이 시험은 값이 비었는지가 아니라 <b>실을 자리가
     * 없는지</b>를 본다.
     */
    @Test
    @DisplayName("목록 한 줄에는 본문을 실을 자리가 없다")
    void hasNowhereToPutTheContent() {
        inquiries.store(AdminInquiryFixtures.received(UUID.randomUUID(), NOW));

        assertThat(listAdminInquiries.list(null, null, null).content()).singleElement();
        assertThat(AdminInquirySummary.class.getRecordComponents())
                .extracting(java.lang.reflect.RecordComponent::getName)
                .containsExactly("id", "category", "title", "status", "createdAt", "answeredAt", "userNickname");
    }

    @Test
    void narrowsToTheRequestedStatus() {
        inquiries.store(AdminInquiryFixtures.received(UUID.randomUUID(), NOW));
        inquiries.store(AdminInquiryFixtures.answered(UUID.randomUUID(), NOW.minusSeconds(60), NOW));

        assertThat(listAdminInquiries.list("RECEIVED", null, null).content())
                .singleElement()
                .extracting(AdminInquirySummary::status)
                .isEqualTo("RECEIVED");
    }
}
