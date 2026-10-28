package com.jaeychoi.omnime.domain.support;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * 운영 채널에 올라가는 문의·신고 한 건.
 *
 * <p>{@code opsReason}은 운영자만 본다 — 사용자에게 가는 글을 만드는 길 어디에도 이 칸을 넘기지 않는다(기획 0절 ②).
 * {@code replyOnConfirm}·{@code replyOnDismiss}는 이미 틀을 씌우고 나가는 문 검사를 지난 글이다.
 *
 * @param inquiryId 문의 건이면 그 문의
 * @param target 신고 건이면 그 대상
 * @param ownerId 문의한 사람. 신고 건은 처음 신고한 사람(받는 사람 목록은 신고 표에서)
 * @param version 버튼에 실린다. 다르면 낡은 버튼이라 실행하지 않는다
 * @param progressNotes 지금까지 보낸 중간 안내 수
 */
public record SupportCase(
        UUID id,
        CaseKind kind,
        Optional<UUID> inquiryId,
        Optional<ReportTarget> target,
        UUID ownerId,
        CaseState state,
        int version,
        CaseTopic topic,
        Optional<String> opsReason,
        Optional<CaseProposal> proposal,
        Optional<String> replyOnConfirm,
        Optional<String> replyOnDismiss,
        int progressNotes,
        Optional<UUID> decidedBy,
        Optional<CaseDecision> decision,
        Optional<Instant> decidedAt,
        Instant createdAt) {

    /** 신고 대상. 종류 이름은 신고 모듈의 것을 글자로 들고 있다 — 도메인끼리 잇지 않는다. */
    public record ReportTarget(String type, UUID id) {
        public ReportTarget {
            Objects.requireNonNull(type, "type");
            Objects.requireNonNull(id, "id");
        }
    }

    public SupportCase {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(ownerId, "ownerId");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(topic, "topic");
        Objects.requireNonNull(createdAt, "createdAt");
        inquiryId = inquiryId == null ? Optional.empty() : inquiryId;
        target = target == null ? Optional.empty() : target;
        opsReason = opsReason == null ? Optional.empty() : opsReason;
        proposal = proposal == null ? Optional.empty() : proposal;
        replyOnConfirm = replyOnConfirm == null ? Optional.empty() : replyOnConfirm;
        replyOnDismiss = replyOnDismiss == null ? Optional.empty() : replyOnDismiss;
        decidedBy = decidedBy == null ? Optional.empty() : decidedBy;
        decision = decision == null ? Optional.empty() : decision;
        decidedAt = decidedAt == null ? Optional.empty() : decidedAt;
        if ((kind == CaseKind.INQUIRY) != inquiryId.isPresent()) {
            throw new IllegalArgumentException("an inquiry case points at exactly one inquiry");
        }
        if ((kind == CaseKind.REPORT) != target.isPresent()) {
            throw new IllegalArgumentException("a report case points at exactly one target");
        }
    }
}
