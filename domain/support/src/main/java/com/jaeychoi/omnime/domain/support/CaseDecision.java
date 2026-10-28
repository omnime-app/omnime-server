package com.jaeychoi.omnime.domain.support;

/** 운영자가 누른 버튼. */
public enum CaseDecision {
    /** 저장된 제안을 그대로 실행한다 — 문의는 [확인] 말을 보내고, 신고는 추천 조치를 한다. */
    CONFIRM,
    /** 아무것도 바꾸지 않고 [무시] 말을 보낸다(신고는 문제 없음으로 닫는다). */
    DISMISS,
    /** 운영자가 고쳐 쓴 글을 마지막 답으로 보낸다. 문의에만 있다 — 신고자에게 가는 말은 틀로만 만든다. */
    REPLY,
    /** 사용자에게 보내지 않고 조사 에이전트를 부른다. */
    INVESTIGATE,
    /** 마지막 답 전에 "확인하고 있습니다"를 보낸다. 건은 열린 채로 남는다. */
    PROGRESS_NOTE
}
