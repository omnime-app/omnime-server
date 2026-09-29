package com.jaeychoi.omnime.domain.admin.activity;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.directory.AdminUserNotFoundException;
import com.jaeychoi.omnime.support.common.CursorPage;
import com.jaeychoi.omnime.support.common.PageRequest;

import lombok.RequiredArgsConstructor;

/**
 * 사람 › 회원 상세의 최근 활동. 요청·등록·거절·설정을 한 줄로 섞어 새것부터 커서로 넘긴다.
 *
 * <p>커서는 마지막 줄의 시각과 열쇠다. 읽을 수 없는 커서는 없는 것으로 본다 — 첫 페이지가 나갈 뿐이라 오류로 세울 이유가 없다
 * (회원 목록과 같다). 한 페이지의 상한을 둔다 — 대량 열람을 구조적으로 막는 자리다.
 */
@RequiredArgsConstructor
public class GetUserActivity {

    public static final int MAX_PAGE_SIZE = 50;

    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final String SEPARATOR = "|";

    private final ActivityTimelineRepository activities;

    public CursorPage<UserActivity> of(UUID userId, String cursor, Integer size) {
        int limit = pageSize(size);
        if (!activities.userExists(userId)) {
            throw new AdminUserNotFoundException(userId);
        }
        List<ActivityRecord> found = activities.findBefore(userId, decode(cursor), limit + 1);
        boolean hasNext = found.size() > limit;
        List<ActivityRecord> content = hasNext ? found.subList(0, limit) : found;
        return new CursorPage<>(
                content.stream().map(UserActivity::of).toList(), hasNext ? encode(content.getLast()) : null, hasNext);
    }

    private static int pageSize(Integer requested) {
        if (requested != null && requested < 1) {
            throw new PageRequest.InvalidPageRequestException("size must be at least 1: " + requested);
        }
        return requested == null ? DEFAULT_PAGE_SIZE : Math.min(requested, MAX_PAGE_SIZE);
    }

    static String encode(ActivityRecord last) {
        String raw = last.at().toString() + SEPARATOR + last.key();
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    static Optional<ActivityTimelineRepository.Position> decode(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return Optional.empty();
        }
        try {
            String raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            int separator = raw.indexOf(SEPARATOR);
            if (separator <= 0 || separator == raw.length() - 1) {
                return Optional.empty();
            }
            return Optional.of(new ActivityTimelineRepository.Position(
                    Instant.parse(raw.substring(0, separator)), raw.substring(separator + 1)));
        } catch (RuntimeException unreadable) {
            return Optional.empty();
        }
    }
}
