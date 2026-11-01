package com.jaeychoi.omnime.domain.admin.directory;

/**
 * 회원 목록 한 줄의 상태. 탈퇴는 표시({@code users.deleted_at})만 남기고 30일 유예 뒤 익명화한다 — 익명화 여부는
 * {@link AdminUserSummary#anonymized()}가 따로 말한다(익명화된 회원도 {@link #WITHDRAWN}이다). 정지는 상태가 아니라 상세의
 * 정지 칸이 말한다 — 정지된 회원도 {@link #ACTIVE}다.
 */
public enum AdminUserStatus {
    ACTIVE,
    WITHDRAWN
}
