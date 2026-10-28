package com.jaeychoi.omnime.domain.support.triage;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.jaeychoi.omnime.domain.support.CaseKind;
import com.jaeychoi.omnime.domain.support.CaseProposal;
import com.jaeychoi.omnime.domain.support.CaseState;
import com.jaeychoi.omnime.domain.support.CaseTopic;
import com.jaeychoi.omnime.domain.support.ReportAction;
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.SupportCases;
import com.jaeychoi.omnime.domain.support.decide.CaseExecutor;
import com.jaeychoi.omnime.domain.support.reply.GuardVerdict;
import com.jaeychoi.omnime.domain.support.reply.ReplyFrame;
import com.jaeychoi.omnime.domain.support.reply.ReplyGuard;
import com.jaeychoi.omnime.domain.support.reply.ReplyTemplates;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 분류 중인 건을 분류하고 다음 자리로 보낸다. 모델의 판단은 받되 정해진 규칙은 여기서 코드로 정한다.
 *
 * <ul>
 *   <li>사용자에게 갈 글은 조각을 받아 {@link ReplyFrame}이 틀을 씌우고 {@link ReplyGuard}를 지나야 쓰인다. 틀에 맞지 않거나 걸리면
 *       초안을 버리고(운영자에게 까닭을 남긴다) [확인] 없이 사람에게 간다
 *   <li>다른 회원의 정보를 묻는 문의는 모델 글을 쓰지 않고 정해진 말로만 답한다
 *   <li>자동 답은 {@link AutoReplyPolicy}가 허락할 때만. 보낸 뒤에 닫는다 — 보내다 실패하면 초안을 단 채 사람에게
 *   <li>신고 추천: 정지 기간은 정해 둔 값 중 가까운 것으로, 모임이 없는 대상(사용자)에 모임 숨김은 추천하지 않는다. 문제 없음은 [확인]을
 *       달지 않는다([무시]와 같다)
 *   <li>판단하지 못했거나 두 번 실패하면 정해진 말만 단 채 사람에게 간다 — 들어온 건이 조용히 사라지지 않는다
 * </ul>
 */
@Slf4j
@RequiredArgsConstructor
public class TriageSupportCase {

    static final int MAX_ATTEMPTS = 2;
    private static final List<Integer> SUSPEND_DAYS = List.of(3, 7, 30);
    private static final Set<String> TARGETS_WITH_TEAM = Set.of("TEAM", "TEAM_SCHEDULE", "TIME_POLL");
    private static final Duration DAY = Duration.ofDays(1);

    private final SupportCases cases;
    private final CaseTriager triager;
    private final AutoReplyPolicy policy;
    private final CaseExecutor executor;
    private final ReplyGuard guard;
    private final ReplyTemplates templates;
    private final TriageSettings settings;
    private final Clock clock;

    private final ReplyFrame frame = new ReplyFrame();

    /** @return 이번에 마친 수 */
    public int runBatch(int limit) {
        Instant now = clock.instant();
        List<SupportCase> claimed = cases.claimForTriage(limit, now, now.minus(settings.staleAfter()));
        for (SupportCase supportCase : claimed) {
            try {
                if (cases.triageAttempts(supportCase.id()) > MAX_ATTEMPTS) {
                    giveUp(supportCase);
                } else if (supportCase.kind() == CaseKind.INQUIRY) {
                    inquiry(supportCase);
                } else {
                    report(supportCase);
                }
            } catch (RuntimeException failure) {
                // 다음 회차가 다시 집는다(시도 횟수가 남아 있으면). 사용자 글은 로그에 남기지 않는다.
                log.warn("support triage failed for case {}: {}", supportCase.id(), failure.toString());
            }
        }
        return claimed.size();
    }

    private void inquiry(SupportCase supportCase) {
        Optional<InquiryTriage> found = safely(() -> triager.triageInquiry(supportCase));
        if (found.isEmpty()) {
            giveUp(supportCase);
            return;
        }
        InquiryTriage triage = found.get();
        CaseTopic topic = triage.topic();
        if (topic == CaseTopic.OTHERS_DATA) {
            String fixed = templates.othersData();
            toPerson(supportCase, topic, reason(triage, "다른 회원 정보 요청 — 정해진 말로만 답한다"), Optional.of(fixed), fixed);
            return;
        }
        String dismissal = templates.dismiss(topic);
        if (triage.answer() == null || triage.answer().isBlank()) {
            // 답을 쓰지 않는 종류다(분류만 했다). 정해진 말을 단 채 사람에게.
            toPerson(supportCase, topic, reason(triage, ""), Optional.empty(), dismissal);
            return;
        }
        Optional<String> framed = frame.wrap(triage.empathy(), triage.answer(), triage.closing());
        if (framed.isEmpty()) {
            toPerson(supportCase, topic, reason(triage, "초안이 답 틀에 맞지 않아 뺐어요"), Optional.empty(), dismissal);
            return;
        }
        GuardVerdict verdict = guard.check(framed.get(), supportCase.ownerId());
        if (!verdict.allowed()) {
            toPerson(
                    supportCase,
                    topic,
                    reason(triage, "초안이 나가는 문 검사에 걸려 뺐어요 " + verdict.hits()),
                    Optional.empty(),
                    dismissal);
            return;
        }
        int autoToday =
                cases.autoRepliesSince(supportCase.ownerId(), clock.instant().minus(DAY));
        if (policy.allows(supportCase.topic(), triage, autoToday)) {
            try {
                executor.answerAutomatically(supportCase, framed.get());
                cases.completeTriage(
                        supportCase.id(),
                        CaseState.AUTO_REPLIED,
                        topic,
                        reason(triage, "자동 답"),
                        Optional.of(new CaseProposal.SendReply()),
                        framed,
                        Optional.of(dismissal),
                        clock.instant());
                return;
            } catch (RuntimeException failure) {
                log.warn("automatic answer failed for case {}: {}", supportCase.id(), failure.toString());
            }
        }
        toPerson(supportCase, topic, reason(triage, ""), framed, dismissal);
    }

    private void report(SupportCase supportCase) {
        Optional<ReportTriage> found = safely(() -> triager.triageReport(supportCase));
        if (found.isEmpty()) {
            giveUp(supportCase);
            return;
        }
        ReportTriage triage = found.get();
        ReportAction action = triage.action();
        String targetType = supportCase.target().orElseThrow().type();
        if (action == ReportAction.HIDE_TEAM && !TARGETS_WITH_TEAM.contains(targetType)) {
            action = ReportAction.NONE;
        }
        Optional<CaseProposal> proposal = action == ReportAction.NONE
                ? Optional.empty()
                : Optional.of(new CaseProposal.Resolve(
                        action,
                        action == ReportAction.SUSPEND_USER
                                ? triage.suspendDays().map(TriageSupportCase::nearest)
                                : Optional.empty()));
        cases.completeTriage(
                supportCase.id(),
                CaseState.AWAITING,
                CaseTopic.REPORT,
                Optional.of(triage.opsReason()).filter(s -> !s.isBlank()),
                proposal,
                Optional.empty(),
                Optional.empty(),
                clock.instant());
    }

    private void toPerson(
            SupportCase supportCase,
            CaseTopic topic,
            Optional<String> reason,
            Optional<String> confirm,
            String dismissal) {
        cases.completeTriage(
                supportCase.id(),
                CaseState.AWAITING,
                topic,
                reason,
                confirm.map(text -> new CaseProposal.SendReply()),
                confirm,
                Optional.of(dismissal),
                clock.instant());
    }

    /** 판단하지 못했다. 정해진 말만 단 채 사람에게 간다. */
    private void giveUp(SupportCase supportCase) {
        boolean inquiry = supportCase.kind() == CaseKind.INQUIRY;
        cases.completeTriage(
                supportCase.id(),
                CaseState.AWAITING,
                supportCase.topic(),
                Optional.of("판단하지 못했어요 — 사람이 봐 주세요"),
                Optional.empty(),
                Optional.empty(),
                inquiry ? Optional.of(templates.dismiss(supportCase.topic())) : Optional.empty(),
                clock.instant());
    }

    private static Optional<String> reason(InquiryTriage triage, String note) {
        String joined = (triage.opsReason() + (note.isBlank() ? "" : " · " + note) + " (확신 " + triage.confidence()
                        + ")")
                .strip();
        return Optional.of(joined);
    }

    private static int nearest(int days) {
        return SUSPEND_DAYS.stream()
                .min((a, b) -> Integer.compare(Math.abs(a - days), Math.abs(b - days)))
                .orElse(7);
    }

    private static <T> Optional<T> safely(java.util.function.Supplier<Optional<T>> call) {
        try {
            return call.get();
        } catch (RuntimeException failure) {
            log.warn("support triager failed: {}", failure.toString());
            return Optional.empty();
        }
    }
}
