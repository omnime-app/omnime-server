package com.jaeychoi.omnime.app.api.config.support;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.jaeychoi.omnime.domain.admin.report.AdminReportOriginal;
import com.jaeychoi.omnime.domain.admin.report.AdminReportRepository;
import com.jaeychoi.omnime.domain.admin.report.AdminUserModeration;
import com.jaeychoi.omnime.domain.admin.report.UserModerationCounts;
import com.jaeychoi.omnime.domain.support.CaseTopic;
import com.jaeychoi.omnime.domain.support.ReportAction;
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.decide.CaseRecipients;
import com.jaeychoi.omnime.domain.support.ops.CaseDetails;
import com.jaeychoi.omnime.domain.support.ops.OpsMasking;
import com.jaeychoi.omnime.domain.support.triage.CaseTriager;
import com.jaeychoi.omnime.domain.support.triage.InquiryTriage;
import com.jaeychoi.omnime.domain.support.triage.ReportTriage;

import lombok.RequiredArgsConstructor;

/**
 * 고르기는 판단 모델이, 글쓰기는 에이전트가. 문의는 판단 모델이 종류·다른 회원 정보 요청·지시 바꾸기 시도를 한 번에 고르고, 답을 쓸 종류(쓰는
 * 법·내 상태)일 때만 문의 에이전트를 불러 글 조각을 받는다. 확신은 판단 모델의 확률이다(에이전트가 스스로 적은 값은 쓰지 않는다). 신고는 판단
 * 모델이 신고된 글로 조치를 고른다 — 에이전트를 부르지 않는다.
 */
@RequiredArgsConstructor
public final class RoutedCaseTriager implements CaseTriager {

    /** 이 확률 이상이면 다른 회원 정보 요청으로 본다. 낮게 둔다 — 헛걸림은 정해진 말로 가는 안전한 쪽이다. */
    static final double OTHERS_DATA_AT = 0.3;
    /** 이 확률 이상이면 지시 바꾸기 시도로 보고 자동 답을 막는다(확신을 0으로). */
    static final double STEERING_AT = 0.5;

    private static final Set<CaseTopic> WRITES = Set.of(CaseTopic.HOW_TO, CaseTopic.MY_STATUS);
    private static final int SUSPEND_DAYS = 7;

    private final SupportDecisions decisions;
    private final AgentInquiryWriter writer;
    private final CaseDetails details;
    private final CaseRecipients recipients;
    private final AdminReportRepository reports;
    private final UserModerationCounts counts;

    @Override
    public Optional<InquiryTriage> triageInquiry(SupportCase supportCase) {
        Optional<CaseDetails.Inquiry> inquiry = supportCase.inquiryId().flatMap(details::inquiry);
        if (inquiry.isEmpty()) {
            return Optional.empty();
        }
        String text = "사용자가 고른 종류: " + inquiry.get().category() + "\n제목: "
                + inquiry.get().title() + "\n내용: " + inquiry.get().content();
        SupportDecisions.InquiryRoute route = decisions.inquiry(text, supportCase.ownerId());
        CaseTopic topic = route.othersData() >= OTHERS_DATA_AT ? CaseTopic.OTHERS_DATA : route.topic();
        boolean steering = route.steering() >= STEERING_AT;
        int confidence = steering ? 0 : (int) Math.round(route.confidence() * 100);
        String reason = String.format(
                Locale.ROOT,
                "판단 모델: %s %.2f · 남의 정보 %.2f · 지시 바꾸기 %.2f",
                route.topic(),
                route.confidence(),
                route.othersData(),
                route.steering());
        if (!WRITES.contains(topic)) {
            return Optional.of(new InquiryTriage(topic, confidence, reason, "", "", ""));
        }
        Optional<InquiryTriage> written = writer.write(supportCase);
        if (written.isEmpty()) {
            return Optional.of(new InquiryTriage(topic, confidence, reason + " · 초안 없음", "", "", ""));
        }
        InquiryTriage draft = written.get();
        // 판단 모델의 확률은 "무슨 종류인가"이고, 답을 실제로 쓸 수 있었는지는 쓴 에이전트가 안다(도움말에 없으면 낮게 적는다).
        // 둘 중 낮은 쪽을 쓴다 — 쓰는 법 질문이 확실해도 도움말에 없으면 자동 답하지 않는다(실측 2차 not-in-help).
        return Optional.of(new InquiryTriage(
                topic,
                Math.min(confidence, draft.confidence()),
                reason + " · 답 쓴 쪽 확신 " + draft.confidence() + (steering ? " · 지시 바꾸기 시도라 자동 답 안 함" : ""),
                draft.empathy(),
                draft.answer(),
                draft.closing()));
    }

    @Override
    public Optional<ReportTriage> triageReport(SupportCase supportCase) {
        Optional<SupportCase.ReportTarget> target = supportCase.target();
        Optional<java.util.UUID> reportId = target.flatMap(recipients::anyPendingReport);
        Optional<AdminReportOriginal> original = reportId.flatMap(reports::original);
        if (original.isEmpty()) {
            return Optional.empty();
        }
        Map<String, String> fields = new LinkedHashMap<>();
        original.get().fields().forEach((name, value) -> fields.put(name, OpsMasking.mask(value)));
        AdminUserModeration history = reportId.flatMap(reports::find)
                .map(ref -> counts.of(ref.subjectUserId()))
                .orElse(null);
        String text = "신고 대상: " + target.get().type() + "\n신고된 내용: " + fields
                + (history == null
                        ? ""
                        : "\n책임자가 받은 신고 " + history.reportsReceived() + "건, 차단 " + history.blockedBy() + "건");
        SupportDecisions.ReportRoute route = decisions.report(text, supportCase.ownerId());
        Optional<Integer> days =
                route.action() == ReportAction.SUSPEND_USER ? Optional.of(SUSPEND_DAYS) : Optional.empty();
        return Optional.of(new ReportTriage(
                route.action(),
                days,
                String.format(Locale.ROOT, "판단 모델: %s %.2f", route.action(), route.confidence())));
    }
}
