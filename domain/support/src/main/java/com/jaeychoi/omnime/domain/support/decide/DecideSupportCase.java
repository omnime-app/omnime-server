package com.jaeychoi.omnime.domain.support.decide;

import java.time.Clock;
import java.util.Optional;

import com.jaeychoi.omnime.domain.support.CaseDecision;
import com.jaeychoi.omnime.domain.support.CaseKind;
import com.jaeychoi.omnime.domain.support.CaseProposal;
import com.jaeychoi.omnime.domain.support.CaseState;
import com.jaeychoi.omnime.domain.support.ReportAction;
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.SupportCases;
import com.jaeychoi.omnime.domain.support.reply.GuardVerdict;
import com.jaeychoi.omnime.domain.support.reply.ReplyGuard;
import com.jaeychoi.omnime.domain.support.reply.ReplyTemplates;

import lombok.RequiredArgsConstructor;

/**
 * 운영 채널의 버튼 하나를 처리한다.
 *
 * <ol>
 *   <li>누른 사람이 짝지은 관리자이고 운영 쓰기를 할 수 있는가
 *   <li>건이 열려 있고 버튼의 버전이 지금 버전인가
 *   <li>기다림 → 실행 중으로 조건부로 바꾼다(두 번 누르기를 여기서 막는다)
 *   <li>실행 직전에 다시 본다 — 제안이 허락된 모양인가, 보낼 글이 나가는 문 검사를 지나는가
 *   <li>실행하고 닫는다. 실패하면 기다림으로 되돌린다
 * </ol>
 *
 * <p><b>문의 하나·신고 하나에 마지막 답은 하나다.</b> [확인]·[무시]·[답변]이 마지막 답이고 보내면 닫힌다. 닫힌 건에는 어떤 버튼도
 * 먹지 않는다. 그 전에는 [중간 안내]를 {@value #MAX_PROGRESS_NOTES}번까지 보낼 수 있다(기획 2026-10-28).
 *
 * <p>실행과 닫기 사이에 서버가 죽으면 건이 실행 중에 남는다. 그 건은 정기 정리가 되찾는다 — 여기서는 다시 보내지 않는다(같은 답을 두 번
 * 보내지 않는 쪽이 낫다).
 */
@RequiredArgsConstructor
public class DecideSupportCase {

    public static final int MAX_PROGRESS_NOTES = 3;

    private final SupportCases cases;
    private final Operators operators;
    private final CaseExecutor executor;
    private final ReplyGuard guard;
    private final ReplyTemplates templates;
    private final Clock clock;

    public Decision decide(OpsInteraction interaction) {
        Optional<Operator> operator =
                operators.findByChannelUser(interaction.channelUserRef()).filter(Operator::canOperate);
        if (operator.isEmpty()) {
            return new Decision.NotAuthorized();
        }
        Optional<SupportCase> found = cases.find(interaction.caseId());
        if (found.isEmpty()) {
            return new Decision.NotFound();
        }
        SupportCase supportCase = found.get();
        if (supportCase.state().closed()) {
            return new Decision.AlreadyClosed(supportCase.decidedBy(), supportCase.decidedAt());
        }
        if (supportCase.version() != interaction.version()) {
            return new Decision.NotApplicable("stale button");
        }
        return switch (interaction.decision()) {
            case CONFIRM -> confirm(supportCase, operator.get());
            case DISMISS -> dismiss(supportCase, operator.get());
            case REPLY -> reply(supportCase, operator.get(), interaction);
            case INVESTIGATE -> investigate(supportCase);
            case PROGRESS_NOTE -> progressNote(supportCase, operator.get(), interaction);
        };
    }

    private Decision confirm(SupportCase supportCase, Operator operator) {
        if (supportCase.proposal().isEmpty()) {
            return new Decision.NotApplicable("nothing to confirm");
        }
        CaseProposal proposal = supportCase.proposal().get();
        if (supportCase.kind() == CaseKind.INQUIRY) {
            if (!(proposal instanceof CaseProposal.SendReply)
                    || supportCase.replyOnConfirm().isEmpty()) {
                return new Decision.NotApplicable("an inquiry can only confirm a stored reply");
            }
            String text = supportCase.replyOnConfirm().get();
            return run(
                    supportCase,
                    operator,
                    CaseDecision.CONFIRM,
                    CaseState.CONFIRMED,
                    Optional.of(text),
                    () -> executor.answerInquiry(supportCase, operator, text));
        }
        if (!(proposal instanceof CaseProposal.Resolve resolve)) {
            return new Decision.NotApplicable("a report can only confirm a resolution");
        }
        String message = templates.reporterOnConfirm(resolve.action());
        return run(
                supportCase,
                operator,
                CaseDecision.CONFIRM,
                CaseState.CONFIRMED,
                Optional.of(message),
                () -> executor.resolveReport(supportCase, operator, resolve.action(), resolve.suspendDays(), message));
    }

    private Decision dismiss(SupportCase supportCase, Operator operator) {
        if (supportCase.kind() == CaseKind.INQUIRY) {
            String text = supportCase.replyOnDismiss().orElseGet(() -> templates.dismiss(supportCase.topic()));
            return run(
                    supportCase,
                    operator,
                    CaseDecision.DISMISS,
                    CaseState.DISMISSED,
                    Optional.of(text),
                    () -> executor.answerInquiry(supportCase, operator, text));
        }
        String message = templates.reporterOnDismiss();
        return run(
                supportCase,
                operator,
                CaseDecision.DISMISS,
                CaseState.DISMISSED,
                Optional.of(message),
                () -> executor.resolveReport(supportCase, operator, ReportAction.NONE, Optional.empty(), message));
    }

    private Decision reply(SupportCase supportCase, Operator operator, OpsInteraction interaction) {
        if (supportCase.kind() != CaseKind.INQUIRY) {
            return new Decision.NotApplicable("a reporter only receives templated messages");
        }
        if (interaction.text().isEmpty()) {
            return new Decision.NotApplicable("a reply needs text");
        }
        String text = interaction.text().get();
        GuardVerdict verdict = guard.check(text, supportCase.ownerId());
        if (!verdict.allowed() && !interaction.sendDespiteWarning()) {
            return new Decision.GuardWarning(verdict.hits());
        }
        return run(
                supportCase,
                operator,
                CaseDecision.REPLY,
                CaseState.CONFIRMED,
                Optional.empty(),
                () -> executor.answerInquiry(supportCase, operator, text));
    }

    private Decision investigate(SupportCase supportCase) {
        if (supportCase.state() != CaseState.AWAITING) {
            return new Decision.NotApplicable("only an awaiting case can be investigated");
        }
        if (!cases.transition(supportCase.id(), CaseState.AWAITING, supportCase.version(), CaseState.INVESTIGATING)) {
            return new Decision.NotApplicable("the case moved on");
        }
        return new Decision.Done(CaseState.INVESTIGATING);
    }

    private Decision progressNote(SupportCase supportCase, Operator operator, OpsInteraction interaction) {
        if (!supportCase.state().acceptsProgressNote()) {
            return new Decision.NotApplicable("progress notes only go out while a person holds the case");
        }
        String text = supportCase.kind() == CaseKind.INQUIRY
                ? interaction.text().orElseGet(templates::inquiryProgress)
                : templates.reporterProgress();
        if (supportCase.kind() == CaseKind.INQUIRY) {
            GuardVerdict verdict = guard.check(text, supportCase.ownerId());
            if (!verdict.allowed() && !interaction.sendDespiteWarning()) {
                return new Decision.GuardWarning(verdict.hits());
            }
        }
        if (!cases.recordProgressNote(
                supportCase.id(), text, operator.adminId(), clock.instant(), MAX_PROGRESS_NOTES)) {
            return new Decision.ProgressLimitReached(MAX_PROGRESS_NOTES);
        }
        executor.sendProgressNote(supportCase, text);
        return new Decision.Done(supportCase.state());
    }

    /**
     * 실행 중으로 잡고, 저장된 글을 마지막으로 한 번 더 검사하고, 실행하고, 닫는다. 저장된 글은 올릴 때 이미 검사를 지났지만, 검사 목록(닉네임
     * 등)은 그 사이에 바뀔 수 있다.
     *
     * @param storedText 저장된 글이면 다시 검사한다. 운영자가 방금 쓴 글은 앞에서 검사했으므로 비운다
     */
    private Decision run(
            SupportCase supportCase,
            Operator operator,
            CaseDecision decision,
            CaseState closedAs,
            Optional<String> storedText,
            Runnable execution) {
        if (supportCase.state() != CaseState.AWAITING) {
            return new Decision.NotApplicable("only an awaiting case can be decided");
        }
        if (storedText.isPresent()
                && supportCase.kind() == CaseKind.INQUIRY
                && !guard.check(storedText.get(), supportCase.ownerId()).allowed()) {
            return new Decision.NotApplicable("the stored reply no longer passes the outbound check");
        }
        if (!cases.transition(supportCase.id(), CaseState.AWAITING, supportCase.version(), CaseState.DECIDING)) {
            return new Decision.NotApplicable("the case moved on");
        }
        try {
            execution.run();
        } catch (RuntimeException failure) {
            cases.revertToAwaiting(supportCase.id());
            return new Decision.Failed(failure.getClass().getSimpleName());
        }
        cases.close(supportCase.id(), closedAs, decision, operator.adminId(), clock.instant());
        return new Decision.Done(closedAs);
    }
}
