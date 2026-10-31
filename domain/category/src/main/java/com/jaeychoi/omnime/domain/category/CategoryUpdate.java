package com.jaeychoi.omnime.domain.category;

/**
 * 카테고리 이름·색 부분 수정. {@code null} 필드는 값을 그대로 둔다는 뜻이다.
 *
 * <p><b>성격은 여기서 바꾸지 않는다.</b> 성격은 {@link ChangeCategoryType}로만 바뀐다 — 그 길이 일정 정리(단계 → 메모 등)를
 * 함께 한다. 전에는 이름을 고칠 때 앱이 성격까지 실어 보내면 정리 없이 성격이 바뀌었고, 모르는 성격(근무)을 기본으로 읽는 옛
 * 앱이 이름만 바꿔도 근무가 기본이 됐다(개인 근무 서버 설계 Q3, 2026-10-31).
 */
public record CategoryUpdate(String name, String color) {}
