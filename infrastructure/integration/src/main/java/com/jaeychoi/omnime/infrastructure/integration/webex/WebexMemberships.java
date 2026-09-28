package com.jaeychoi.omnime.infrastructure.integration.webex;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Webex {@code GET /v1/memberships}(List Memberships) 응답. 제공자 DTO는 이 모듈 밖으로 나가지 않는다.
 *
 * <p>문서: https://developer.webex.com/docs/api/v1/memberships/list-memberships — {@code roomId}는 "Limit
 * results to a specific room, by ID.", {@code personId}는 "Limit results to a specific person, by ID." 두
 * 필터를 함께 걸면 그 방의 그 사람 멤버십만 온다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record WebexMemberships(List<Item> items) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Item(String roomId, String personId) {}

    /** 필터를 믿지 않고 한 번 더 견준다. 필터가 무시돼 방 전체가 와도 다른 사람의 멤버십으로 참이 되지 않는다. */
    boolean includes(String roomId, String personId) {
        return items != null
                && items.stream()
                        .anyMatch(item ->
                                item != null && roomId.equals(item.roomId()) && personId.equals(item.personId()));
    }
}
