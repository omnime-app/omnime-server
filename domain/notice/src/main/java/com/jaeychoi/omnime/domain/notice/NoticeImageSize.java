package com.jaeychoi.omnime.domain.notice;

/** 사진의 픽셀 크기. 앱이 사진을 받기 전에 그 비율만큼 빈칸을 그려 두는 데 쓴다 — 늦게 온 사진이 글을 밀어내지 않는다. */
public record NoticeImageSize(int width, int height) {}
