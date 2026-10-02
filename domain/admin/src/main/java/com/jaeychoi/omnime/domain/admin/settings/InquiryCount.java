package com.jaeychoi.omnime.domain.admin.settings;

/** 기간 안에 들어온 문의를 종류별로. */
public record InquiryCount(String category, long count) {}
