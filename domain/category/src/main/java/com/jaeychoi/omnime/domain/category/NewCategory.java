package com.jaeychoi.omnime.domain.category;

/**
 * 카테고리 생성 요청. 색은 클라이언트가 준 원문 그대로({@code #RRGGBB}) 받아 도메인에서 검증한다.
 *
 * <p>{@code type}이 {@code null}이면 {@link CategoryType#PLAIN}이다. 성격을 모르는 앱(1.5.x)이 이 칸 없이
 * 보내는데 거절하면 업데이트하지 않은 사람의 종류 만들기가 죽는다.
 */
public record NewCategory(String name, String color, CategoryType type) {

    public NewCategory {
        type = type == null ? CategoryType.PLAIN : type;
    }
}
