package com.jaeychoi.omnime.domain.admin;

/**
 * 관리자 권한. 셋뿐인 이유는 이 콘솔이 하는 일이 셋으로 갈리기 때문이다 — 지표를 보는 것,
 * 운영 콘텐츠를 쓰는 것, 관리자 계정을 다루는 것.
 *
 * <p>순서가 포함 관계다. 위가 아래를 전부 할 수 있다.
 */
public enum AdminRole {
    /** 지표 조회만. 대부분의 계정이 여기 있어야 한다. */
    VIEWER,
    /** 공지·약관 발행과 문의 답변까지. */
    OPERATOR,
    /** 관리자 계정 추가와 정지까지. */
    OWNER;

    /**
     * 이 등급이 {@code minimum} 이상인가. <b>포함 관계를 펼치는 자리는 여기 하나뿐이다</b> — 권한
     * 문자열을 늘리거나 설정에 목록을 적으면 같은 규칙이 두 곳에 살고, 등급을 추가하는 날 한쪽만
     * 바뀐다.
     */
    public boolean satisfies(AdminRole minimum) {
        return ordinal() >= minimum.ordinal();
    }

    /** 운영 쓰기(공지 발행, 문의 답변)를 할 수 있는가. */
    public boolean canOperate() {
        return this != VIEWER;
    }

    /** 다른 관리자 계정을 다룰 수 있는가. */
    public boolean canManageAdmins() {
        return this == OWNER;
    }
}
