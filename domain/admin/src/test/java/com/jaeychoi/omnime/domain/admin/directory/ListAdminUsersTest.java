package com.jaeychoi.omnime.domain.admin.directory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PageResult;

/** 화면이 보낸 쪽 번호와 크기를 어떻게 받는지 고정한다 — 상한은 화면 값을 믿지 않는 자리다. */
class ListAdminUsersTest {

    private final AtomicReference<String> askedQuery = new AtomicReference<>();
    private final AtomicReference<AdminUserStatusFilter> askedStatus = new AtomicReference<>();
    private final AtomicReference<PageRequest> asked = new AtomicReference<>();
    private final ListAdminUsers listAdminUsers = new ListAdminUsers(new AdminUserDirectoryRepository() {
        @Override
        public PageResult<AdminUserSummary> findPage(
                String query, AdminUserStatusFilter status, PageRequest pageRequest) {
            askedStatus.set(status);
            askedQuery.set(query);
            asked.set(pageRequest);
            return new PageResult<>(List.of(), pageRequest.page(), pageRequest.size(), 0);
        }

        @Override
        public Optional<AdminUserDetail> findDetail(UUID userId) {
            return Optional.empty();
        }
    });

    @Test
    @DisplayName("쪽 번호는 그대로, 크기는 50에서 잘린다")
    void capsSizeAndKeepsPage() {
        listAdminUsers.list(null, null, 3, 500);

        assertThat(asked.get()).isEqualTo(new PageRequest(3, ListAdminUsers.MAX_PAGE_SIZE));
    }

    @Test
    @DisplayName("크기를 안 보내면 20이고, 공백 검색어는 없는 것으로 본다")
    void defaultsSizeAndDropsBlankQuery() {
        listAdminUsers.list("  ", null, 0, null);

        assertThat(asked.get()).isEqualTo(new PageRequest(0, 20));
        assertThat(askedQuery.get()).isNull();
        assertThat(askedStatus.get()).isEqualTo(AdminUserStatusFilter.ALL);
    }

    @Test
    @DisplayName("상태 거르기는 그대로 넘긴다")
    void passesStatusFilter() {
        listAdminUsers.list(null, AdminUserStatusFilter.WITHDRAWN, 0, null);

        assertThat(askedStatus.get()).isEqualTo(AdminUserStatusFilter.WITHDRAWN);
    }

    @Test
    @DisplayName("음수 쪽과 1보다 작은 크기는 틀린 요청이다")
    void rejectsNegativePageAndEmptySize() {
        assertThatThrownBy(() -> listAdminUsers.list(null, null, -1, 30))
                .isInstanceOf(PageRequest.InvalidPageRequestException.class);
        assertThatThrownBy(() -> listAdminUsers.list(null, null, 0, 0))
                .isInstanceOf(PageRequest.InvalidPageRequestException.class);
    }
}
