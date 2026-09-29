package com.jaeychoi.omnime.domain.admin.activity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.directory.AdminUserNotFoundException;
import com.jaeychoi.omnime.support.common.CursorPage;
import com.jaeychoi.omnime.support.common.PageRequest;

class GetUserActivityTest {

    private static final UUID USER = UUID.randomUUID();
    private static final Instant AT = Instant.parse("2026-09-20T04:00:00Z");

    private final List<Optional<ActivityTimelineRepository.Position>> asked = new ArrayList<>();

    @Test
    @DisplayName("한 건 더 읽어 다음 페이지가 있는지 알고, 커서는 마지막 줄의 자리다")
    void readsOneMoreToKnowWhetherANextPageExists() {
        GetUserActivity activities = new GetUserActivity(timeline(3));

        CursorPage<UserActivity> first = activities.of(USER, null, 2);
        CursorPage<UserActivity> next = activities.of(USER, first.nextCursor(), 2);

        assertThat(first.content()).hasSize(2);
        assertThat(first.hasNext()).isTrue();
        assertThat(next.hasNext()).isFalse();
        assertThat(asked.get(1)).contains(new ActivityTimelineRepository.Position(AT.minusSeconds(1), "q:1"));
    }

    @Test
    @DisplayName("읽을 수 없는 커서는 첫 페이지다")
    void anUnreadableCursorIsTheFirstPage() {
        new GetUserActivity(timeline(0)).of(USER, "not-a-cursor", null);

        assertThat(asked).containsExactly(Optional.empty());
    }

    @Test
    @DisplayName("없는 회원은 404, 0 이하의 크기는 400이다")
    void rejectsAnUnknownUserAndANonPositiveSize() {
        GetUserActivity activities = new GetUserActivity(timeline(0));

        assertThatThrownBy(() -> activities.of(UUID.randomUUID(), null, null))
                .isInstanceOf(AdminUserNotFoundException.class);
        assertThatThrownBy(() -> activities.of(USER, null, 0))
                .isInstanceOf(PageRequest.InvalidPageRequestException.class);
    }

    @Test
    @DisplayName("요약은 사용자 글 없이 보낸 방식·결과·개수로 쓴다")
    void summariesUseMethodsOutcomesAndCountsOnly() {
        assertThat(summary(new ActivityRecord(AT, ActivityKind.REQUEST, "q:1", "image", "found", 2, 2)))
                .isEqualTo("요청 · 사진 → 일정 2개 발견 → 2개 등록");
        assertThat(summary(new ActivityRecord(AT, ActivityKind.REQUEST, "q:2", "memo", "no_schedule", 0, 0)))
                .isEqualTo("요청 · 메모 → 일정 없음");
        assertThat(summary(new ActivityRecord(AT, ActivityKind.REGISTRATION, "p:1", "EDIT_COURSE", "edited", 0, 0)))
                .isEqualTo("고쳐서 등록 · 코스 고치기");
        assertThat(summary(new ActivityRecord(AT, ActivityKind.REJECTION, "p:2", "CREATE", null, 0, 0)))
                .isEqualTo("거절 · 새 일정");
        assertThat(summary(new ActivityRecord(AT, ActivityKind.SETTING, "a:1", "automation", "MANUAL", 0, 0)))
                .isEqualTo("자동화 기본 · MANUAL");
        assertThat(UserActivity.of(new ActivityRecord(AT, ActivityKind.SETTING, "a:1", "automation", "MANUAL", 0, 0))
                        .kind())
                .isEqualTo("setting");
    }

    private static String summary(ActivityRecord record) {
        return UserActivity.of(record).summary();
    }

    private ActivityTimelineRepository timeline(int total) {
        return new ActivityTimelineRepository() {
            @Override
            public boolean userExists(UUID userId) {
                return userId.equals(USER);
            }

            @Override
            public List<ActivityRecord> findBefore(UUID userId, Optional<Position> before, int limit) {
                asked.add(before);
                int skip = before.isPresent() ? 2 : 0;
                List<ActivityRecord> rows = new ArrayList<>();
                for (int i = skip; i < total && rows.size() < limit; i++) {
                    rows.add(new ActivityRecord(
                            AT.minusSeconds(i), ActivityKind.REQUEST, "q:" + i, "text", "found", 1, 1));
                }
                return rows;
            }
        };
    }
}
