package com.jaeychoi.omnime.domain.support.intake;

import java.time.Duration;
import java.util.Optional;

import com.jaeychoi.omnime.domain.support.CaseKind;
import com.jaeychoi.omnime.domain.support.CaseState;
import com.jaeychoi.omnime.domain.support.CaseTopic;
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.SupportCases;
import com.jaeychoi.omnime.domain.support.SupportSettings;
import com.jaeychoi.omnime.domain.support.reply.ReplyTemplates;
import com.jaeychoi.omnime.support.common.UuidV7;

import lombok.RequiredArgsConstructor;

/**
 * 접수된 문의·신고에서 건을 연다. 정해진 규칙은 여기서 코드로 정한다 — 모델에게 맡기지 않는다.
 *
 * <ul>
 *   <li>스위치가 꺼져 있으면 아무것도 하지 않는다. 접수 자체는 그대로 된다
 *   <li>문의: 하루 상한을 넘었으면 에이전트를 부르지 않고 바로 사람에게(기다림). 사용자가 고른 종류로 첫 분류를 정해 둔다
 *   <li>신고: 같은 대상의 열린 건이 있으면 새 건을 만들지 않는다 — 운영자는 대상 하나에 버튼 하나를 본다
 *   <li>분류 에이전트가 꺼져 있으면 바로 사람에게(기다림) — 문의에는 종류별 [무시] 말을 달아 둔다
 * </ul>
 */
@RequiredArgsConstructor
public class OpenSupportCase {

    private static final Duration DAY = Duration.ofDays(1);

    private final SupportCases cases;
    private final SupportSettings settings;
    private final ReplyTemplates templates;

    /** @return 새로 연 건. 껐거나 이미 있으면 비어 있다 */
    public Optional<SupportCase> forInquiry(NewInquiry inquiry) {
        if (!settings.enabled()) {
            return Optional.empty();
        }
        int today = cases.inquiriesOpenedSince(
                inquiry.userId(), inquiry.receivedAt().minus(DAY));
        boolean toPerson = !settings.triageEnabled() || today >= settings.inquiryDailyLimit();
        CaseState first = toPerson ? CaseState.AWAITING : CaseState.TRIAGING;
        CaseTopic topic = topicOf(inquiry.category());
        SupportCase opened = new SupportCase(
                UuidV7.generate(inquiry.receivedAt()),
                CaseKind.INQUIRY,
                Optional.of(inquiry.inquiryId()),
                Optional.empty(),
                inquiry.userId(),
                first,
                0,
                topic,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                toPerson ? Optional.of(templates.dismiss(topic)) : Optional.empty(),
                0,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                inquiry.receivedAt());
        return cases.open(opened) ? Optional.of(opened) : Optional.empty();
    }

    /** @return 새로 연 건. 껐거나 같은 대상의 열린 건이 있으면 비어 있다 */
    public Optional<SupportCase> forReport(NewReport report) {
        if (!settings.enabled()) {
            return Optional.empty();
        }
        SupportCase.ReportTarget target = new SupportCase.ReportTarget(report.targetType(), report.targetId());
        if (cases.findOpenReport(target).isPresent()) {
            return Optional.empty();
        }
        SupportCase opened = new SupportCase(
                UuidV7.generate(report.receivedAt()),
                CaseKind.REPORT,
                Optional.empty(),
                Optional.of(target),
                report.reporterId(),
                settings.triageEnabled() ? CaseState.TRIAGING : CaseState.AWAITING,
                0,
                CaseTopic.REPORT,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                0,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                report.receivedAt());
        // 찾기와 넣기 사이에 다른 신고가 먼저 열었으면 유니크 색인이 막는다 — 그때도 건은 하나다.
        return cases.open(opened) ? Optional.of(opened) : Optional.empty();
    }

    /** 사용자가 고른 종류 중 분류가 정해지는 것만 옮긴다. 결제·계정은 이 값으로 자동 답이 막힌다. */
    private static CaseTopic topicOf(String category) {
        return switch (category) {
            case "PAYMENT" -> CaseTopic.PAYMENT;
            case "ACCOUNT" -> CaseTopic.ACCOUNT;
            case "BUG" -> CaseTopic.BUG;
            default -> CaseTopic.UNKNOWN;
        };
    }
}
