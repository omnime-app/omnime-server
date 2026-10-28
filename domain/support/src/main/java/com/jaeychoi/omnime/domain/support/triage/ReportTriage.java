package com.jaeychoi.omnime.domain.support.triage;

import java.util.Objects;
import java.util.Optional;

import com.jaeychoi.omnime.domain.support.ReportAction;

/** 신고 분류 에이전트가 낸 추천. 사용자에게 갈 글이 아예 없다 — 신고자에게 가는 말은 정해진 틀로만 만든다. */
public record ReportTriage(ReportAction action, Optional<Integer> suspendDays, String opsReason) {
    public ReportTriage {
        Objects.requireNonNull(action, "action");
        suspendDays = suspendDays == null ? Optional.empty() : suspendDays;
        opsReason = opsReason == null ? "" : opsReason.strip();
    }
}
