package com.jaeychoi.omnime.domain.support;

/** 신고 건의 조치. 관리자 모듈의 신고 처리와 같은 셋이고, 잇는 일은 조립(app:api)이 한다. */
public enum ReportAction {
    SUSPEND_USER,
    HIDE_TEAM,
    NONE
}
