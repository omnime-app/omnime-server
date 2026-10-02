package com.jaeychoi.omnime.domain.admin.marketing;

/** 보낸 기록 한 줄. 보낸 관리자의 이메일은 가린 값이다 — 다른 관리 화면과 같은 규칙이다. */
public record MarketingCampaignSummary(MarketingCampaign campaign, String requestedByEmail) {}
