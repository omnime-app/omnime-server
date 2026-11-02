package com.jaeychoi.omnime.domain.admin.directory;

/** 회원 목록을 상태로 거르기. 기본은 {@link #ALL} — 이 인자가 생기기 전에도 목록은 탈퇴한 회원까지 모두 보였다. */
public enum AdminUserStatusFilter {
    ALL,
    /** 탈퇴하지 않은 회원(정지된 회원 포함). */
    ACTIVE,
    /** 탈퇴한 회원(유예 중·익명화됨 모두). */
    WITHDRAWN
}
