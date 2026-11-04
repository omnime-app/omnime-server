package com.jaeychoi.omnime.domain.roster;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 근무표의 지금 상태에서는 할 수 없는 일이다(409). 예: 다듬기 전에 칸을 칠하기, 신청 받기 근무표를 시작하기. */
public class RosterStateException extends DomainException {

    public enum Reason {
        /** 다듬기(EDITING)에서만 칸을 바꾼다. */
        NOT_EDITING,
        /** 만드는 중·대안 고르기·다듬기·게시 뒤 편집에서만 멤버·특정 날 인원을 바꾼다(신청 받는 중에는 바꾸지 않는다). */
        NOT_CHANGEABLE,
        /** 신청 받기 근무표는 다듬기를 바로 시작하지 않는다 — 신청 받기 시작(open-requests)과 닫기를 지난다. */
        REQUESTS_NOT_AVAILABLE,
        /** 다듬기(EDITING)나 게시 뒤 편집에서만 게시한다. */
        NOT_PUBLISHABLE,
        /** 아직 게시하지 않았다 — 게시된 표·오늘 근무·내 근무는 없다. */
        NOT_PUBLISHED,
        /** 직접 배정 근무표에는 신청이 없다. */
        NOT_REQUESTS_MODE,
        /** 신청 받는 중(REQUESTING)이 아니다 — 신청 받기 시작은 만드는 중에서만, 닫기·다시 알리기는 받는 중에서만. */
        NOT_REQUESTING,
        /** 신청이 마감됐다 — 받는 중이 아니거나 마감 시각이 지났다. */
        REQUESTS_CLOSED,
        /** 물어보기가 이미 답했거나 닫혔다. */
        ASK_CLOSED,
        /**
         * 지금은 계산할 수 없다 — 만드는 중이거나 아직 신청을 받는 중이다. 빈 칸만 채우기는 다듬을 표(다듬기·게시 뒤 편집)가 있어야 한다.
         */
        NOT_SOLVABLE,
        /** 이미 도는 WHAT_IF가 너무 많다 — 끝나면 다시 보낸다. */
        TOO_MANY_RUNS,
        /** 고를 수 없는 대안이다 — 대안 다섯 계산의 대안이 아니거나, 근무표가 고를 수 있는 상태가 아니다. */
        CANDIDATE_NOT_CHOOSABLE,
        /** 빈 칸만 채우기를 계산한 뒤 다듬기가 바뀌었다 — 다시 계산한다. */
        DRAFT_CHANGED,
        /** 되돌릴 수 없다 — 적용하지 않았거나 이미 되돌렸거나 그 뒤 다듬기가 바뀌었다. */
        FILL_NOT_UNDOABLE,
        /**
         * 지난날이다 — 게시된 적이 있는 근무표는 근무표 시간대의 오늘보다 앞선 날을 바꾸지 않는다(칠하기·바꾸기·특정 날 인원·물어보기). 오늘은 바꿀
         * 수 있다. 기간이 다 지난 근무표는 계산도 하지 않는다.
         */
        DAY_PASSED,
        /**
         * 바꾸려던 칸이 그사이 바뀌었다 — 말로 칸을 바꾸는 카드(Omni)가 본 칸이 지금 근무표에 없다. 다시 보고 다시 말한다.
         */
        CELLS_CHANGED,
        /** 계산이 대기·실행 중이다 — 끝난 뒤 다시 한다(회원으로 전환, 설계 S4 — 대안 결과의 근무 멤버가 엇갈리지 않게). */
        SOLVING,
        /** 근무표 기간이 끝났다 — 임시 멤버는 근무표와 함께 끝나 회원으로 전환하지 않는다(설계 S3). */
        ENDED
    }

    private final Reason reason;

    public RosterStateException(UUID rosterId, RosterStatus status, Reason reason) {
        super("roster " + rosterId + " is " + status + ": " + reason);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
