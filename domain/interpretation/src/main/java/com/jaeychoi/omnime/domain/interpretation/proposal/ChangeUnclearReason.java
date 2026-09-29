package com.jaeychoi.omnime.domain.interpretation.proposal;

/**
 * 변경이 대상에서 <b>왜 애매한지</b>. {@link ProposalReviewReason#CHANGE_UNCLEAR}일 때만 있다(2026-09-29 기획 "일정 변경 규칙 정하기").
 * 제안은 맞게 읽었는데 대상의 모양 때문에 무엇을 바라는지 둘 이상으로 읽히는 경우다 — 자동으로 넣지 않고 묻는다.
 *
 * <p>{@code reviewReason}을 쪼개지 않고 칸을 따로 두는 이유는 {@link TargetNotFoundReason}과 같다. 옛 앱은 {@code CHANGE_UNCLEAR}를 모르는
 * 확인 사유로 읽어 일반 확인 카드를 그리고, 새 앱만 이 값으로 문구를 가른다.
 *
 * <p><b>선언 차례가 우선순위다.</b> 대상이 여럿이거나 한 대상에 둘 이상 걸리면 앞의 것 하나를 싣는다 — 사용자가 먼저 정해야 하는 것이
 * 앞이다(반영이 안 되는 것 → 범위 → 겹침 → 모양).
 *
 * <p>수락하면 따로 적은 것 말고는 지금 규칙대로 반영한다 — 카드가 보여 준 바뀐 뒤({@code targetAfter})가 그 값이다.
 */
public enum ChangeUnclearReason {

    /** 끝이 시작보다 앞선다(결정 8). 누르고서야 실패하지 않게 제안 때 묻는다. 수락해도 반영하지 않는다(지금처럼 거절). */
    END_BEFORE_START,

    /**
     * 반복 계열에 날짜를 못 박았다({@code date}·{@code startAt}, 결정 11) — "이번 회차만"인지 계열 전체인지 모른다. 모델이 이번
     * 회차만({@code THIS})이라고 읽었으면 서지 않는다. <b>수락 본문에 {@code occurrenceScope}가 없으면 이번 회차만 반영한다</b>(옛 앱도) —
     * 계열 전체로 옮기면 그 앞 회차가 사라진다. {@code ALL}을 보내면 계열 전체다.
     */
    SERIES_DATE_FIXED,

    /** 이번 회차만 옮기는데 옮겨 갈 날에 같은 계열의 다른 회차가 이미 있다(결정 12). 수락하면 그날 둘이 된다. */
    OCCURRENCE_COLLIDES,

    /** 기념일(해마다 도는 종일 일정)에 시각을 말했다(결정 13). 수락하면 시각은 버리고 종일로 둔다 — 날짜를 말했으면 그 날짜로 옮긴다. */
    ANNIVERSARY_TIME,

    /** 여러 날 종일에 시각을 말했다(끝은 말하지 않음, 결정 2) — 첫날만인지 기간을 지킬지 모른다. 수락하면 첫날 한 시간이다. */
    MULTI_DAY_ALL_DAY_TIME,

    /** 종일을 풀라고만 했다(시각·시작·끝·분 이동 없음, 결정 6) — 몇 시인지 모른다. 수락하면 그날 0시부터 한 시간이다. */
    NO_TIME_GIVEN
}
