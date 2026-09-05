package com.jaeychoi.omnime.domain.admin;

/**
 * 감사 로그에 남길 행동. 열린 문자열이 아니라 열거인 이유는, 나중에 "무엇을 남기기로 했었나"를
 * 이 파일 하나로 답할 수 있어야 하기 때문이다.
 */
public enum AdminAuditAction {
    SIGN_IN,
    /** 사용자 한 명의 상세를 열었다. */
    VIEW_USER,
    /** 해석 잡의 입력 원문을 열었다. 가림을 걷어낸 순간이라 따로 남긴다. */
    VIEW_JOB_INPUT,
    /**
     * 문의 한 건을 열었다. 목록에는 본문이 실리지 않으므로, 사용자가 쓴 글을 실제로 읽은 순간은
     * 여기뿐이다 — 목록이 내용을 감추는 것과 이 기록은 한 쌍이다.
     */
    VIEW_INQUIRY,
    ANSWER_INQUIRY,
    PUBLISH_NOTICE,
    PUBLISH_POLICY,
    /** 다른 관리자 계정을 추가하거나 정지했다. */
    MANAGE_ADMIN
}
