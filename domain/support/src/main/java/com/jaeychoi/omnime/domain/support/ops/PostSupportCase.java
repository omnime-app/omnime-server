package com.jaeychoi.omnime.domain.support.ops;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

import com.jaeychoi.omnime.domain.support.CaseKind;
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.SupportCases;

import lombok.RequiredArgsConstructor;

/**
 * 기다림 건을 운영 채널에 올리고, 버튼을 누른 뒤에는 그 메시지를 지금 상태로 고친다. <b>한 건은 한 번만 올린다</b> — 집는 순간 시도를
 * 적고, 실패해도 다시 올리지 않는다. 올리지 못한 건도 콘솔 목록에는 있다.
 */
@RequiredArgsConstructor
public class PostSupportCase {

    private final SupportCases cases;
    private final CaseDetails details;
    private final CaseViews views;
    private final OpsChannel channel;
    private final Clock clock;

    /** @return 이번에 올린 수 */
    public int postWaiting(int limit) {
        List<SupportCase> claimed = cases.claimUnposted(limit, clock.instant());
        int posted = 0;
        for (SupportCase supportCase : claimed) {
            Optional<String> ref = channel.post(supportCase.kind(), view(supportCase));
            if (ref.isPresent()) {
                cases.recordOpsMessage(supportCase.id(), ref.get());
                posted++;
            }
        }
        return posted;
    }

    /** 올린 메시지를 건의 지금 상태로 고친다. 올린 적이 없으면 아무것도 하지 않는다. */
    public void refresh(java.util.UUID caseId) {
        Optional<SupportCase> found = cases.find(caseId);
        Optional<String> ref = cases.opsMessage(caseId);
        if (found.isEmpty() || ref.isEmpty()) {
            return;
        }
        channel.update(ref.get(), view(found.get()));
    }

    private OpsCaseView view(SupportCase supportCase) {
        return supportCase.kind() == CaseKind.INQUIRY
                ? views.of(supportCase, supportCase.inquiryId().flatMap(details::inquiry), Optional.empty())
                : views.of(supportCase, Optional.empty(), supportCase.target().flatMap(details::report));
    }
}
