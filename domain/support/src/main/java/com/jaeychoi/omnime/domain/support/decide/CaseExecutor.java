package com.jaeychoi.omnime.domain.support.decide;

import java.util.Optional;

import com.jaeychoi.omnime.domain.support.ReportAction;
import com.jaeychoi.omnime.domain.support.SupportCase;

/**
 * 버튼이 고른 일을 실제로 한다. 관리자 모듈의 문의 답·신고 처리를 부르는 일은 조립(app:api)이 채운다 — 거기서 다시 하는 검사(이미 답함·
 * 이미 처리함)가 그대로 걸린다. 받는 사람은 건에서 정해진다 — 이 포트에 사람을 고르는 칸이 없다.
 */
public interface CaseExecutor {

    /** 문의에 마지막 답을 적고 문의한 사람에게 알린다. */
    void answerInquiry(SupportCase supportCase, Operator operator, String text);

    /**
     * 신고를 처리하고 같은 대상의 기다리던 신고를 모두 닫는다. 신고한 사람에게 남길 말은 처리 쪽이 조치에 맞는 정해진 말로 남긴다 — 콘솔에서
     * 처리해도 같은 말이 남는다.
     */
    void resolveReport(SupportCase supportCase, Operator operator, ReportAction action, Optional<Integer> suspendDays);

    /** 분류 에이전트가 허락된 종류에 바로 답한다. 관리자가 없다. */
    void answerAutomatically(SupportCase supportCase, String text);

    /** 마지막 답 전의 중간 안내를 보낸다 — 문의는 문의한 사람에게, 신고는 신고한 사람마다. */
    void sendProgressNote(SupportCase supportCase, String text);
}
