package com.jaeychoi.omnime.domain.admin.behavior;

import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/** 모임 퍼널의 마지막 단계를 서버 표에서 센다 — 앱 이벤트로는 알 수 없거나 틀릴 수 있는 진실값이다. */
public interface TeamFunnelServerCounts {

    /** 기간 안에 만든 모임에 기간 안에 첫 멤버(모임장 아닌 사람)가 들어온 모임장 수. */
    long ownersWithFirstMember(MetricWindow window, boolean excludeTestUsers);

    /** 기간 안에 가입 신청이 받아들여진 사람 수. */
    long approvedApplicants(MetricWindow window, boolean excludeTestUsers);
}
