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
    /** 공지를 새로 썼다. 사용자 전체에게 나가는 글이라 누가 썼는지가 남아야 한다. */
    PUBLISH_NOTICE,
    /** 공지를 고쳤다. 사용자가 이미 읽은 글이 바뀔 수 있어 쓴 기록만으로는 답할 수 없다. */
    EDIT_NOTICE,
    /** 공지를 지웠다. 지워진 뒤에는 그 글이 있었다는 사실을 이 로그 말고는 말할 자리가 없다. */
    DELETE_NOTICE,
    PUBLISH_POLICY,
    /** 다른 관리자 계정을 추가하거나 정지했다. */
    MANAGE_ADMIN,
    /** 회원의 이번 달 AI 일정 변환 사용량을 초기화했다. 콘솔이 회원을 고치는 경로라 누가 풀어 줬는지가 남아야 한다. */
    RESET_USER_USAGE,
    /**
     * 회원에게 기한을 정해 Plus·광고 제거를 주었다. 돈을 받지 않고 유료 기능을 여는 경로라 누가 왜 줬는지가
     * 남아야 한다 — 이유는 권한 자체에, 누가는 여기에 남는다.
     */
    GRANT_ENTITLEMENT,
    /** 관리자가 준 권한을 거뒀다. */
    REVOKE_ENTITLEMENT
}
