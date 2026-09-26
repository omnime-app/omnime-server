package com.jaeychoi.omnime.domain.category;

import java.util.Optional;
import java.util.UUID;

/** 사람마다 하나인 "공유" 종류의 색. 한 번도 바꾸지 않았으면 비어 있다. */
public interface SharedCategoryColors {

    Optional<String> colorOf(UUID userId);

    /** 있으면 바꾸고 없으면 만든다. {@code color}는 이미 {@code #RRGGBB} 대문자다. */
    void save(UUID userId, String color);
}
