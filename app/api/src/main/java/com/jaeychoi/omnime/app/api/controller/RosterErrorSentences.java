package com.jaeychoi.omnime.app.api.controller;

import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.swap.InvalidRosterSwapException;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwapStateException;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplate;

/**
 * 근무표·근무 바꾸기 오류의 사용자 문장. 앱의 같은 화면({@link ApiExceptionHandler})과 Omni 근무 에이전트가 같은 문장을 쓴다 — 말로 막혀도 앱에서
 * 막힐 때와 같은 말이다(기획 2026-10-30 2-1절 "오류 문구 그대로").
 */
public final class RosterErrorSentences {

    private RosterErrorSentences() {}

    public static String of(InvalidRosterException e) {
        String limit = e.limit().map(String::valueOf).orElse("");
        return switch (e.reason()) {
            case TITLE_BLANK -> "근무표 이름을 적어 주세요.";
            case TITLE_TOO_LONG -> "근무표 이름은 " + Roster.MAX_TITLE_LENGTH + "자까지 적을 수 있어요.";
            case NAME_BLANK -> "근무 규칙 이름을 적어 주세요.";
            case NAME_TOO_LONG -> "근무 규칙 이름은 " + RosterTemplate.MAX_NAME_LENGTH + "자까지 적을 수 있어요.";
            case PERIOD_ORDER -> "종료일을 시작일과 같거나 뒤로 정해 주세요.";
            case PERIOD_TOO_LONG -> "근무표 기간은 " + limit + "일까지 정할 수 있어요.";
            case MEMBER_LIMIT -> "근무표마다 최대 " + limit + "명까지 추가할 수 있어요.";
            case MEMBER_DAYS_LIMIT -> "근무할 멤버를 줄이거나 기간을 줄여 주세요.";
            case NOT_TEAM_MEMBER -> "근무표에는 모임 멤버만 넣을 수 있어요.";
            case DUPLICATE_MEMBER -> "같은 멤버가 두 번 들어 있어요.";
            case NOT_ROSTER_MEMBER -> "근무표의 근무할 멤버가 아니에요.";
            case INVALID_WEEKLY_MAX -> "주간 최대 근무일수는 0~7일로 설정해 주세요.";
            case DATE_OUTSIDE_PERIOD -> "근무표 기간 안의 날짜를 골라 주세요.";
            case INVALID_COUNT -> "인원은 0~99명으로 정해 주세요.";
            case DUPLICATE_CELL -> "같은 칸이 두 번 들어 있어요.";
            case POSITION_NOT_ALLOWED -> "이 멤버는 그 포지션을 할 수 없어요.";
            case REQUEST_DEADLINE_NOT_ALLOWED -> "신청 마감은 신청 받기로 만든 근무표에서만 정할 수 있어요.";
            case TOO_MANY_CHANGES -> "한 번에 바꾸는 칸이 너무 많아요.";
            case TIMEZONE_REQUIRED -> "근무표에 시간대를 하나 이상 정해 주세요.";
            case INVALID_TIMEZONE -> "알 수 없는 시간대예요.";
            case LOCATION_TOO_LONG -> "장소는 " + limit + "자까지 적을 수 있어요.";
            case NOTES_TOO_LONG -> "메모는 " + limit + "자까지 적을 수 있어요.";
            case INVALID_REMINDER -> "미리 알림 시간을 다시 골라 주세요.";
            case UNKNOWN_SHIFT -> "근무표에 없는 근무 시간대예요.";
            case UNKNOWN_POSITION -> "근무표에 없는 포지션이에요.";
            case INVALID_DEADLINE -> "신청 마감은 지금 이후, 근무표 첫날 전으로 정해 주세요.";
            case TOO_MANY_OFF_WISHES -> "휴무 희망은 " + limit + "개까지 낼 수 있어요.";
            case TOO_MANY_UNAVAILABLE -> "‘안 돼요’는 " + limit + "일까지 낼 수 있어요.";
            case INVALID_DESIRED_SHIFT_COUNT -> "원하는 근무 수는 0~" + limit + "일로 정해 주세요.";
            case REQUEST_NOTE_TOO_LONG -> "하고 싶은 말은 " + limit + "자까지 적을 수 있어요.";
            case INVALID_REQUEST -> "신청할 날마다 표시를 골라 주세요.";
            case MEMBER_UNAVAILABLE -> "이 멤버는 그날 ‘안 돼요’로 신청했어요. 물어보고 배정해 주세요.";
            case INVALID_RELAX -> "반드시 지킬 조건만 풀어 볼 수 있어요.";
            case INVALID_SOLVE_REQUEST -> "계산 요청을 다시 확인해 주세요.";
            case INVALID_CHOICE -> "보기 중에서 골라 주세요.";
            case GUEST_NAME_BLANK -> "임시 멤버 이름을 적어 주세요.";
            case GUEST_NAME_TOO_LONG -> "임시 멤버 이름은 최대 " + RosterMember.MAX_GUEST_NAME_LENGTH + "자까지 적을 수 있어요.";
            case DUPLICATE_GUEST_NAME -> "같은 이름의 임시 멤버가 이미 있어요.";
            case NOT_GUEST -> "임시 멤버가 아니에요.";
            case ALREADY_ROSTER_MEMBER -> "이미 이 근무표에 있는 멤버예요.";
        };
    }

    public static String of(RosterStateException e) {
        return switch (e.reason()) {
            case NOT_EDITING -> "다듬기 중인 근무표에서만 칸을 바꿀 수 있어요.";
            case NOT_CHANGEABLE -> "현재 상태의 근무표에서는 바꿀 수 없어요.";
            case REQUESTS_NOT_AVAILABLE -> "신청 받기 근무표는 신청을 받은 뒤 다듬어요.";
            case NOT_PUBLISHABLE -> "다듬는 중인 근무표만 게시할 수 있어요.";
            case NOT_PUBLISHED -> "아직 게시하지 않은 근무표예요.";
            case NOT_REQUESTS_MODE -> "신청 받기 근무표가 아니에요.";
            case NOT_REQUESTING -> "신청을 받는 중인 근무표가 아니에요.";
            case REQUESTS_CLOSED -> "신청이 마감됐어요.";
            case ASK_CLOSED -> "이미 답했거나 마감된 물어보기예요.";
            case NOT_SOLVABLE -> "현재 상태의 근무표는 계산할 수 없어요.";
            case TOO_MANY_RUNS -> "이미 여러 근무표를 만들고 있어요. 잠시 후 다시 시도해 주세요.";
            case CANDIDATE_NOT_CHOOSABLE -> "고를 수 없는 근무표예요.";
            case DRAFT_CHANGED -> "근무표가 변경됐어요. 빈 칸을 다시 채워 주세요.";
            case FILL_NOT_UNDOABLE -> "되돌릴 수 없어요.";
            case DAY_PASSED -> "지난 날짜의 근무는 바꿀 수 없어요.";
            case CELLS_CHANGED -> CHANGED_MEANWHILE;
            case SOLVING -> "근무표를 만드는 중이에요. 끝난 뒤 다시 시도해 주세요.";
            case ENDED -> "끝난 근무표에서는 회원으로 전환할 수 없어요.";
        };
    }

    public static String of(InvalidRosterSwapException e) {
        return switch (e.reason()) {
            case INVALID_KIND -> "바꿀 방법을 다시 골라 주세요.";
            case CELL_NOT_FOUND -> "근무를 찾지 못했어요.";
            case INVALID_TARGET -> "이 멤버와는 근무를 바꿀 수 없어요.";
            case SAME_SHIFT -> "같은 근무끼리는 바꿀 수 없어요.";
            case TARGET_WORKS_THAT_DAY -> "그날 이미 근무하는 멤버예요. 근무를 맞바꿔 주세요.";
            case POSITION_NOT_ALLOWED -> "맡을 수 없는 포지션이에요.";
            case MEMBER_UNAVAILABLE -> "그날 안 되는 멤버예요.";
            case MESSAGE_TOO_LONG -> "하고 싶은 말은 " + RosterSwap.MAX_MESSAGE_LENGTH + "자까지 적을 수 있어요.";
        };
    }

    public static String of(RosterSwapStateException e) {
        return switch (e.reason()) {
            case DISABLED -> "이 근무표는 근무 바꾸기를 허용하지 않아요.";
            case SHIFT_BUSY -> "이미 맞바꾸는 중인 근무예요.";
            case EXPIRED -> "시간이 지나 근무 바꾸기가 닫혔어요.";
            case STALE -> "근무표가 바뀌어 근무 바꾸기가 닫혔어요.";
            case NO_CANDIDATES -> "맡을 수 있는 사람이 없어요.";
            case HAS_CANDIDATES -> "맡을 수 있는 사람이 있어요. 대신할 사람 찾기로 물어봐 주세요.";
            case OWNER_EDITS -> "모임장은 근무표 편집에서 바로 바꿀 수 있어요.";
            case TAKEN -> "다른 멤버가 맡았어요.";
            case CANNOT_TAKE -> "지금은 이 근무를 맡을 수 없어요.";
            case NOT_ALLOWED -> "이미 답했거나 닫힌 근무 바꾸기예요.";
        };
    }

    private static final String CHANGED_MEANWHILE = "그사이 근무표가 바뀌었어요. 다시 확인해 주세요.";

    /**
     * 회원으로 전환하면 새로 생기는 조건 위반 수가 확인 창이 본 수와 다르다. 지금 생기는 위반이 있으면 그 수를, 없으면(그사이 줄었다) 근무표가
     * 바뀌었다고 말한다.
     */
    public static String conversionUnconfirmed(int violations) {
        return violations > 0 ? "전환하면 근무 조건 위반이 " + violations + "건 생겨요. 다시 확인해 주세요." : CHANGED_MEANWHILE;
    }

    /** 말로 바꾼 칸이 조건을 어기는데 "조건 무시하고 변경"로 확인받지 않았다(그사이 근무표가 바뀌었다). */
    public static final String EDIT_BREAKS_CONDITIONS = "바꾸면 근무 조건을 어겨요. 다시 확인해 주세요.";
}
