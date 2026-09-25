package com.jaeychoi.omnime.domain.integration.poll;

import java.util.List;

/**
 * 글 목록 한 쪽. {@code nextCursor}는 다음 쪽을 부를 때 그대로 돌려주는 값이고 비어 있으면 끝이다. 안의
 * 모양은 읽기 어댑터만 안다.
 */
public record PolledPostPage(List<PolledPost> posts, String nextCursor) {

    public PolledPostPage {
        posts = List.copyOf(posts);
    }

    public boolean hasNext() {
        return nextCursor != null && !nextCursor.isBlank();
    }
}
