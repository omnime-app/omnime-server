package com.jaeychoi.omnime.domain.admin.directory;

import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PageResult;

import lombok.RequiredArgsConstructor;

/**
 * 회원 목록. <b>감사 로그를 남기지 않는다</b> — 페이지를 넘길 때마다 쌓이면 정작 한 사람을 열어 본
 * 기록이 그 사이에 묻힌다. 남길 것은 {@link GetAdminUser}가 남긴다.
 *
 * <p>한 번에 가져갈 수 있는 수에 상한을 둔다. <b>대량 열람을 구조적으로 막는 자리</b>다 — 내보내기
 * 경로를 두지 않는 것과 같은 이유이고, 화면이 요청한 값을 그대로 믿으면 그 둘이 소용없어진다.
 */
@RequiredArgsConstructor
public class ListAdminUsers {

    /** 한 페이지의 상한. 화면이 더 큰 값을 보내도 여기서 잘린다. */
    public static final int MAX_PAGE_SIZE = 50;

    private static final int DEFAULT_PAGE_SIZE = 20;

    private final AdminUserDirectoryRepository users;

    /** {@code page}는 0부터 센다. 음수는 {@link PageRequest}가 400으로 막는다. {@code status}가 비면 전체다. */
    public PageResult<AdminUserSummary> list(String query, AdminUserStatusFilter status, int page, Integer size) {
        return users.findPage(
                normalized(query),
                status == null ? AdminUserStatusFilter.ALL : status,
                new PageRequest(page, pageSize(size)));
    }

    /** 공백만 있는 검색어는 없는 것으로 본다. 그러지 않으면 아무도 찾지 못하는 조회가 돈다. */
    private static String normalized(String query) {
        if (query == null || query.isBlank()) {
            return null;
        }
        return query.strip();
    }

    /** 0 이하는 틀린 요청이라 400이다(다른 목록과 같게). 상한을 넘는 것은 상한까지 준다. */
    private static int pageSize(Integer requested) {
        if (requested != null && requested < 1) {
            throw new PageRequest.InvalidPageRequestException("size must be at least 1: " + requested);
        }
        if (requested == null) {
            return DEFAULT_PAGE_SIZE;
        }
        return Math.min(requested, MAX_PAGE_SIZE);
    }
}
