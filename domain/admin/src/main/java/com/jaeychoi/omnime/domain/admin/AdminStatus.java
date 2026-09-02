package com.jaeychoi.omnime.domain.admin;

/** 관리자 계정 상태. 계정을 지우는 대신 막는다 — 지우면 그가 남긴 감사 로그가 주인을 잃는다. */
public enum AdminStatus {
    ACTIVE,
    SUSPENDED
}
