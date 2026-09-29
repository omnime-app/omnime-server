package com.jaeychoi.omnime.domain.admin.registration;

/**
 * 사용자가 보낸 요청이 남긴 제안이 어떻게 됐나(④ 등록 결과). 제안 하나는 다섯 중 하나다.
 *
 * <ul>
 *   <li>{@code tapped} — 사람이 확인하고 수락했다(확인 사유가 있었고 수락·되돌림 상태, 고쳐서 추가가 아니다).
 *   <li>{@code automatic} — 확인 없이 반영됐다(확인 사유가 없고 수락·되돌림 상태).
 *   <li>{@code edited} — 제안 카드의 "고쳐서 추가"로 수락했다({@code accepted_edited}).
 *   <li>{@code rejected} — 거절했다. 사용자가 "무시"를 눌렀거나 대화에서 "그거 넣지 마"로 닫았다.
 *   <li>{@code pending} — 아직 고르지 않았다.
 * </ul>
 *
 * <p><b>캘린더 등록 = {@code tapped + automatic + edited}</b>다. 반영한 취소를 되돌린 것({@code REVERTED})도 한 번 캘린더에
 * 들어간 것이라 등록으로 센다. 고쳐 말해 새 제안으로 바뀐 것({@code CORRECTED})과 다시 보내기가 거둔 옛 제안은 어느 쪽도
 * 아니라 {@code total}에서도 뺀다.
 */
public record RegistrationOutcomes(long tapped, long automatic, long edited, long rejected, long pending, long total) {

    public static RegistrationOutcomes of(long tapped, long automatic, long edited, long rejected, long pending) {
        return new RegistrationOutcomes(
                tapped, automatic, edited, rejected, pending, tapped + automatic + edited + rejected + pending);
    }

    public static RegistrationOutcomes none() {
        return of(0, 0, 0, 0, 0);
    }

    /** 캘린더에 들어간 제안 수. */
    public long registered() {
        return tapped + automatic + edited;
    }
}
