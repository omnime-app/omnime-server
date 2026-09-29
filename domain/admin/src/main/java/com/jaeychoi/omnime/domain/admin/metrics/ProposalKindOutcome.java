package com.jaeychoi.omnime.domain.admin.metrics;

/**
 * 제안 조치({@code CREATE}·{@code UPDATE}·{@code CANCEL}·{@code ADD_STEPS}·{@code EDIT_STEPS}·{@code EDIT_COURSE}) 하나의
 * 등록·거절. 기간 안에 만들어진 제안을 모든 출처(메신저 자동 포함)에서 센다.
 *
 * <ul>
 *   <li>{@code registered} — 캘린더에 들어갔다(눌러서·자동·고쳐서, 반영한 취소를 되돌린 것 포함).
 *   <li>{@code rejected} — 거절했다(무시, 대화에서 닫음). 다시 보내기가 거둔 옛 제안은 사람이 거절한 것이 아니라 뺀다.
 *   <li>{@code pending} — 아직 고르지 않았다.
 *   <li>{@code total} — 셋의 합. 고쳐 말해 새 제안으로 바뀐 것({@code CORRECTED})은 어느 쪽도 아니라 뺀다.
 * </ul>
 *
 * <p>비율은 {@code total}에 대한 것이다. 확인 없이 반영되는 조치(생성)는 등록 비율이 자동화 설정을 따라 높게 나온다 — 사람이 고른
 * 것만 보려면 AI로 등록의 등록 결과를 본다.
 */
public record ProposalKindOutcome(
        String kind,
        long total,
        long registered,
        long rejected,
        long pending,
        double registeredRate,
        double rejectedRate) {

    public static ProposalKindOutcome of(String kind, long registered, long rejected, long pending) {
        long total = registered + rejected + pending;
        return new ProposalKindOutcome(
                kind,
                total,
                registered,
                rejected,
                pending,
                total == 0 ? 0d : (double) registered / total,
                total == 0 ? 0d : (double) rejected / total);
    }
}
