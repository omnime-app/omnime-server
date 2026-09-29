package com.jaeychoi.omnime.domain.category;

import java.util.UUID;

/**
 * 한 사람이 가질 수 있는 카테고리 수. <b>가입 때 심어 준 기본 다섯도 이 수에 든다</b> — 이름·색·성격을
 * 바꿀 수 있어 그 사람의 종류이고, 목록에 보이는 줄 수와 세는 수가 다르면 화면이 셈을 설명하지 못한다.
 *
 * <p>요금제를 도메인이 알면 안 되므로 포트로 둔다. 무엇이 이 수를 정하는지는 {@code app:api}가 맡는다.
 */
public interface CategoryLimit {

    int maxCategoriesFor(UUID userId);
}
