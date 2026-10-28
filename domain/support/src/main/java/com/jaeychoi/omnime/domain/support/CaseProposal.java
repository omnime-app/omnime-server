package com.jaeychoi.omnime.domain.support;

import java.util.Objects;
import java.util.Optional;

/** [확인]이 실행할 것. 올릴 때 저장해 둔 그대로 실행한다 — 버튼은 모델을 다시 부르지 않는다. */
public sealed interface CaseProposal {

    /** 문의: 저장된 [확인] 말을 보낸다. 글 자체는 건의 {@code replyOnConfirm}에 있다. */
    record SendReply() implements CaseProposal {}

    /**
     * 신고: 조치한다.
     *
     * @param suspendDays 정지 기간. 비어 있으면 풀 때까지. 정지가 아니면 비어 있다
     */
    record Resolve(ReportAction action, Optional<Integer> suspendDays) implements CaseProposal {
        public Resolve {
            Objects.requireNonNull(action, "action");
            suspendDays = suspendDays == null ? Optional.empty() : suspendDays;
            if (action != ReportAction.SUSPEND_USER && suspendDays.isPresent()) {
                throw new IllegalArgumentException("only a suspension has a duration");
            }
        }
    }
}
