package com.jaeychoi.omnime.domain.admin.registration;

/** 지운 길 하나({@code deleted_via})의 지운 일정 수와 그중 Omni(AI)가 만든 수. */
public record DeletedVia(String via, long total, long omni) {}
