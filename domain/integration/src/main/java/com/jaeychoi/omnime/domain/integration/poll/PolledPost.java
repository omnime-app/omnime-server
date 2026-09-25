package com.jaeychoi.omnime.domain.integration.poll;

import java.time.Instant;

/**
 * 방에서 읽어 온 글 하나. 본문은 제공자 표기(밴드의 {@code <band:refer>} 같은 태그)를 걷어 낸 글자다 —
 * 걷는 일은 제공자를 아는 읽기 어댑터가 한다.
 *
 * <p>{@code createdAt}은 글이 처음 올라온 시각이다. 고친 글도 이 값은 그대로다(밴드는 고친 시각을 주지
 * 않는다).
 */
public record PolledPost(String externalPostId, String text, Instant createdAt) {

    public boolean hasText() {
        return text != null && !text.isBlank();
    }
}
