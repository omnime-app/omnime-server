package com.jaeychoi.omnime.domain.category;

/** 카테고리 생성 요청. 색은 클라이언트가 준 원문 그대로({@code #RRGGBB}) 받아 도메인에서 검증한다. */
public record NewCategory(String name, String color) {}
