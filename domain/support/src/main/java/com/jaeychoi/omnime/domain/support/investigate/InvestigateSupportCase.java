package com.jaeychoi.omnime.domain.support.investigate;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.jaeychoi.omnime.domain.support.CaseKind;
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.SupportCases;
import com.jaeychoi.omnime.domain.support.ops.CaseViews;
import com.jaeychoi.omnime.domain.support.ops.OpsChannel;
import com.jaeychoi.omnime.domain.support.ops.PostSupportCase;
import com.jaeychoi.omnime.domain.support.reply.ReplyGuard;
import com.jaeychoi.omnime.domain.support.reply.ReplyTemplates;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 조사 중인 건을 조사하고, 결과를 운영 채널의 그 메시지 스레드에 올리고, 건을 다시 기다림으로 돌린다.
 *
 * <ul>
 *   <li>조사 결과의 글은 운영 채널(운영자)에만 간다. 사용자에게 가는 [확인] 말은 근거가 받친 안내 코드값에 미리 써 둔 문장으로만
 *       바뀐다(문의만). 코드값이 없으면 앞의 말을 그대로 둔다
 *   <li>조사 동안 사용자에게는 아무것도 가지 않는다 — 마지막 답은 돌아온 건의 버튼으로 간다
 *   <li>조사가 실패해도 건은 기다림으로 돌아간다(근거 없음으로 올린다)
 * </ul>
 */
@Slf4j
@RequiredArgsConstructor
public class InvestigateSupportCase {

    private final SupportCases cases;
    private final CaseInvestigator investigator;
    private final EvidenceCheck check;
    private final ReplyTemplates templates;
    private final ReplyGuard guard;
    private final CaseViews views;
    private final OpsChannel channel;
    private final PostSupportCase post;
    private final Clock clock;

    public int runBatch(int limit, java.time.Duration staleAfter) {
        Instant now = clock.instant();
        List<SupportCase> claimed = cases.claimForInvestigation(limit, now, now.minus(staleAfter));
        for (SupportCase supportCase : claimed) {
            try {
                run(supportCase);
            } catch (RuntimeException failure) {
                log.warn("support investigation failed for case {}: {}", supportCase.id(), failure.toString());
            }
        }
        return claimed.size();
    }

    private void run(SupportCase supportCase) {
        Investigation result = safely(supportCase)
                .map(check::verify)
                .orElseGet(() -> new Investigation(
                        Investigation.Outcome.INCONCLUSIVE,
                        List.of(),
                        List.of("조사하지 못했어요"),
                        List.of(),
                        0,
                        UserGuidance.NONE));
        Optional<String> confirm = supportCase.replyOnConfirm();
        if (supportCase.kind() == CaseKind.INQUIRY && result.guidance() != UserGuidance.NONE) {
            String guided = templates.guidance(result.guidance());
            if (guard.check(guided, supportCase.ownerId()).allowed()) {
                confirm = Optional.of(guided);
            }
        }
        cases.recordInvestigation(supportCase.id(), result, clock.instant());
        cases.opsMessage(supportCase.id()).ifPresent(ref -> channel.thread(ref, views.investigation(result)));
        cases.finishInvestigation(supportCase.id(), confirm, clock.instant());
        post.refresh(supportCase.id());
    }

    private Optional<SubmittedInvestigation> safely(SupportCase supportCase) {
        try {
            return investigator.investigate(supportCase);
        } catch (RuntimeException failure) {
            log.warn("support investigator failed: {}", failure.toString());
            return Optional.empty();
        }
    }
}
