package com.jaeychoi.omnime.domain.support.ops;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.support.CaseDecision;
import com.jaeychoi.omnime.domain.support.CaseKind;
import com.jaeychoi.omnime.domain.support.CaseProposal;
import com.jaeychoi.omnime.domain.support.CaseState;
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.SupportSettings;
import com.jaeychoi.omnime.domain.support.ops.OpsCaseView.Button;
import com.jaeychoi.omnime.domain.support.ops.OpsCaseView.Draft;
import com.jaeychoi.omnime.domain.support.ops.OpsCaseView.Field;
import com.jaeychoi.omnime.domain.support.ops.OpsCaseView.Style;
import com.jaeychoi.omnime.domain.support.ops.OpsCaseView.Tone;

import lombok.RequiredArgsConstructor;

/**
 * 건 → 운영 채널에 보일 모양. 사용자는 별칭으로, 글은 가려서. 버튼은 지금 상태에서 누를 수 있는 것만 단다 — 닫힌 건에는 버튼이 없고, 신고에는
 * [답변]이 없고(신고자에게 가는 말은 틀로만), 조사 에이전트가 없으면 [조사]가 없다.
 */
@RequiredArgsConstructor
public class CaseViews {

    private static final int MAX_BODY = 1500;
    private static final DateTimeFormatter WHEN =
            DateTimeFormatter.ofPattern("M월 d일 HH:mm").withZone(ZoneId.of("Asia/Seoul"));

    private final SupportSettings settings;

    public OpsCaseView of(
            SupportCase supportCase, Optional<CaseDetails.Inquiry> inquiry, Optional<CaseDetails.Report> report) {
        return supportCase.kind() == CaseKind.INQUIRY
                ? inquiryView(supportCase, inquiry)
                : reportView(supportCase, report);
    }

    private OpsCaseView inquiryView(SupportCase supportCase, Optional<CaseDetails.Inquiry> details) {
        String title = "문의 · " + details.map(CaseDetails.Inquiry::category).orElse("-") + " — "
                + details.map(d -> "\"" + OpsMasking.mask(d.title()) + "\"").orElse("(찾지 못함)");
        String body = details.map(d -> truncate(OpsMasking.mask(d.content()))).orElse("");
        List<Field> fields = new ArrayList<>();
        fields.add(new Field("사용자", OpsMasking.alias(supportCase.ownerId())));
        fields.add(
                new Field("받은 때", details.map(d -> WHEN.format(d.receivedAt())).orElse("-")));
        fields.add(new Field("분류", supportCase.topic().name()));
        supportCase.opsReason().ifPresent(reason -> fields.add(new Field("까닭", OpsMasking.mask(reason))));
        List<Draft> drafts = new ArrayList<>();
        supportCase.replyOnConfirm().ifPresent(text -> drafts.add(new Draft("사용자에게 보낼 말 · [확인]", text)));
        supportCase.replyOnDismiss().ifPresent(text -> drafts.add(new Draft("사용자에게 보낼 말 · [무시]", text)));
        List<Draft> shown = supportCase.state() == CaseState.AUTO_REPLIED
                ? supportCase
                        .replyOnConfirm()
                        .map(text -> List.of(new Draft("보낸 답", text)))
                        .orElse(List.of())
                : supportCase.state().closed() ? List.of() : drafts;
        return new OpsCaseView(
                closedTitle(supportCase, title),
                supportCase.state().closed() ? Tone.DONE : Tone.WAITING,
                body,
                fields,
                shown,
                buttons(supportCase),
                footer(supportCase));
    }

    private OpsCaseView reportView(SupportCase supportCase, Optional<CaseDetails.Report> details) {
        SupportCase.ReportTarget target = supportCase.target().orElseThrow();
        String title = "신고 · " + target.type();
        List<Field> fields = new ArrayList<>();
        fields.add(new Field("대상", target.type() + " " + target.id().toString().substring(0, 8)));
        fields.add(new Field("신고한 사람", details.map(d -> d.reporters() + "명").orElse("-")));
        fields.add(new Field("사유", details.map(d -> reasons(d.reasons())).orElse("-")));
        fields.add(new Field(
                "처음 신고", details.map(d -> WHEN.format(d.firstReportedAt())).orElse("-")));
        supportCase
                .proposal()
                .filter(CaseProposal.Resolve.class::isInstance)
                .map(CaseProposal.Resolve.class::cast)
                .ifPresent(resolve -> fields.add(new Field("추천", actionLabel(resolve))));
        supportCase.opsReason().ifPresent(reason -> fields.add(new Field("근거", OpsMasking.mask(reason))));
        return new OpsCaseView(
                closedTitle(supportCase, title),
                supportCase.state().closed() ? Tone.DONE : Tone.DANGER,
                "신고된 내용은 콘솔의 신고함에서 봐요.",
                fields,
                List.of(),
                buttons(supportCase),
                footer(supportCase));
    }

    /** 조사 결과 — 운영자만 본다. 확인된 것(근거 번호와 함께)·확인하지 못한 것·근거. 버튼은 원래 메시지에 있다. */
    public OpsCaseView investigation(com.jaeychoi.omnime.domain.support.investigate.Investigation result) {
        var outcome = result.outcome() == com.jaeychoi.omnime.domain.support.investigate.Investigation.Outcome.CONFIRMED
                ? "확인된 것 " + result.findings().size() + " · 확인하지 못한 것 "
                        + result.gaps().size()
                : "근거가 모자라 결론을 내리지 않았어요";
        StringBuilder body = new StringBuilder();
        if (!result.findings().isEmpty()) {
            body.append("확인된 것\n");
            result.findings().forEach(finding -> body.append("[")
                    .append(String.join(",", finding.evidenceIds()))
                    .append("] ")
                    .append(finding.statement())
                    .append("\n"));
        }
        if (!result.gaps().isEmpty()) {
            body.append("\n확인하지 못한 것\n");
            result.gaps().forEach(gap -> body.append("· ").append(gap).append("\n"));
        }
        if (result.droppedUnsupported() > 0) {
            body.append("\n근거가 없어 뺀 줄 ").append(result.droppedUnsupported()).append("개");
        }
        List<Field> fields = result.evidence().stream()
                .limit(12)
                .map(evidence -> new Field(
                        evidence.id() + " · " + evidence.source()
                                + evidence.at()
                                        .map(at -> " · " + WHEN.format(at))
                                        .orElse(""),
                        OpsMasking.mask(evidence.text())))
                .toList();
        Optional<String> footer = result.guidance() == com.jaeychoi.omnime.domain.support.investigate.UserGuidance.NONE
                ? Optional.of("사용자 안내 없음 — [확인] 말은 그대로예요")
                : Optional.of("사용자 안내: " + result.guidance().name() + " — [확인] 말을 바꿨어요");
        return new OpsCaseView(
                "조사 결과 — " + outcome, Tone.WAITING, body.toString(), fields, List.of(), List.of(), footer);
    }

    private List<Button> buttons(SupportCase supportCase) {
        if (supportCase.state() != CaseState.AWAITING) {
            return List.of();
        }
        List<Button> buttons = new ArrayList<>();
        int version = supportCase.version();
        if (supportCase.kind() == CaseKind.INQUIRY) {
            if (supportCase.replyOnConfirm().isPresent()) {
                buttons.add(button(supportCase, CaseDecision.CONFIRM, version, "확인", Style.SUCCESS));
            }
            buttons.add(button(supportCase, CaseDecision.DISMISS, version, "무시", Style.SECONDARY));
            buttons.add(button(supportCase, CaseDecision.REPLY, version, "답변", Style.PRIMARY));
        } else {
            supportCase
                    .proposal()
                    .filter(CaseProposal.Resolve.class::isInstance)
                    .map(CaseProposal.Resolve.class::cast)
                    .ifPresent(resolve -> buttons.add(button(
                            supportCase, CaseDecision.CONFIRM, version, "확인 · " + actionLabel(resolve), Style.DANGER)));
            buttons.add(button(supportCase, CaseDecision.DISMISS, version, "무시(문제 없음)", Style.SECONDARY));
        }
        // 조사는 문의한 사람의 기록을 본다 — 신고는 신고한 사람의 기록이 아니라 신고된 글이 근거라 [조사]를 달지 않는다.
        if (settings.investigationEnabled() && supportCase.kind() == CaseKind.INQUIRY) {
            buttons.add(button(supportCase, CaseDecision.INVESTIGATE, version, "조사", Style.SECONDARY));
        }
        buttons.add(button(supportCase, CaseDecision.PROGRESS_NOTE, version, "중간 안내", Style.SECONDARY));
        return buttons;
    }

    private static Button button(
            SupportCase supportCase, CaseDecision decision, int version, String label, Style style) {
        return new Button(ButtonIds.button(supportCase.id(), decision, version), label, style);
    }

    private static String closedTitle(SupportCase supportCase, String title) {
        return switch (supportCase.state()) {
            case CONFIRMED -> "✓ 확인함 · " + title;
            case DISMISSED -> "✓ 무시함 · " + title;
            case AUTO_REPLIED -> "✓ 자동 답함 · " + title;
            case INVESTIGATING -> "조사 중 · " + title;
            default -> title;
        };
    }

    private static Optional<String> footer(SupportCase supportCase) {
        if (supportCase.progressNotes() > 0 && !supportCase.state().closed()) {
            return Optional.of("중간 안내 " + supportCase.progressNotes() + "번 보냄");
        }
        return supportCase.decidedAt().map(at -> "처리한 때 " + WHEN.format(at));
    }

    private static String actionLabel(CaseProposal.Resolve resolve) {
        return switch (resolve.action()) {
            case SUSPEND_USER -> resolve.suspendDays()
                    .map(days -> days + "일 정지")
                    .orElse("정지(풀 때까지)");
            case HIDE_TEAM -> "모임 숨김";
            case NONE -> "문제 없음";
        };
    }

    private static String reasons(Map<String, Long> reasons) {
        return reasons.entrySet().stream()
                .map(entry -> entry.getKey() + " " + entry.getValue())
                .collect(Collectors.joining(", "));
    }

    private static String truncate(String text) {
        return text.length() <= MAX_BODY ? text : text.substring(0, MAX_BODY) + "…";
    }
}
