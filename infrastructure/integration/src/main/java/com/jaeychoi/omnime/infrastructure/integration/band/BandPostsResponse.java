package com.jaeychoi.omnime.infrastructure.integration.band;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * {@code GET /v2/band/posts}의 응답. 우리가 읽는 것은 글 id·본문·올린 시각과 다음 쪽 파라미터뿐이다. 사진·댓글·작성자는
 * 받지만 버린다(본문만 읽는다 — 결정 2026-09-25).
 *
 * <p>밴드는 실패도 HTTP 200에 {@code result_code}로 싣는다. 1이 성공이다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record BandPostsResponse(
        @JsonProperty("result_code") Integer resultCode, @JsonProperty("result_data") Data resultData) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Data(Paging paging, List<Item> items) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Paging(@JsonProperty("next_params") NextParams nextParams) {}

    /** 문서: 다음 쪽은 이 값을 파라미터로 그대로 붙여 부른다. {@code band_key}·{@code access_token}도 오지만 우리 것을 쓴다. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record NextParams(String after, String limit) {}

    /** {@code created_at}은 epoch 밀리초다(문서: "Time is shown in epoch value", 예 1444288237000). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Item(@JsonProperty("post_key") String postKey, String content, @JsonProperty("created_at") Long createdAt) {}

    boolean isSuccess() {
        return resultCode != null && resultCode == 1;
    }
}
