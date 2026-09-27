package com.jaeychoi.omnime.domain.category;

/** 카테고리 부분 수정 요청. {@code null} 필드는 값을 그대로 둔다는 뜻이다 — 성격도 같다. */
public record CategoryUpdate(String name, String color, CategoryType type) {

    /** 성격은 그대로 두는 같은 수정. */
    CategoryUpdate keepingType() {
        return new CategoryUpdate(name, color, null);
    }
}
