package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.inquiry.Inquiry;
import com.jaeychoi.omnime.domain.inquiry.InquiryCategory;
import com.jaeychoi.omnime.domain.support.InMemorySupportCases;
import com.jaeychoi.omnime.domain.support.SupportSettings;
import com.jaeychoi.omnime.domain.support.intake.OpenSupportCase;
import com.jaeychoi.omnime.domain.support.reply.ReplyTemplates;

/** 문의 id는 무작위 UUID다 — 때를 꺼내려다 건을 못 열던 일(2026-10-29 운영)이 다시 나지 않게. */
class SupportIntakesTest {

    private static final Instant NOW = Instant.parse("2026-10-29T03:00:00Z");

    @Test
    void opensACaseForAnInquiryWhoseIdCarriesNoTime() {
        InMemorySupportCases cases = new InMemorySupportCases();
        SupportIntakes intakes = new SupportIntakes(
                new OpenSupportCase(cases, new SupportSettings(true, 10, true, false), new ReplyTemplates()),
                Clock.fixed(NOW, ZoneOffset.UTC));
        Inquiry inquiry = Inquiry.receive(UUID.randomUUID(), InquiryCategory.BUG, "동기화가 멈춰요", "어제부터 안 들어와요", null);

        intakes.inquiries().received(inquiry);

        assertThat(cases.all()).singleElement().satisfies(opened -> {
            assertThat(opened.inquiryId()).contains(inquiry.id());
            assertThat(opened.createdAt()).isEqualTo(NOW);
        });
    }
}
