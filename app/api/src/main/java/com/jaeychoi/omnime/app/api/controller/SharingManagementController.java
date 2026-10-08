package com.jaeychoi.omnime.app.api.controller;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.ShareLinkController.LinkRole;
import com.jaeychoi.omnime.app.api.controller.spec.SharingManagementApiSpec;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.sharing.manage.ListMySharing;
import com.jaeychoi.omnime.domain.schedule.sharing.manage.ManageScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.manage.MySharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.manage.MySharingPage;
import com.jaeychoi.omnime.domain.schedule.sharing.manage.SharingSummary;
import com.jaeychoi.omnime.domain.schedule.sharing.manage.StopSharing;

import lombok.RequiredArgsConstructor;

/** 공유 관리 — 사람의 자리 바꾸기·빼기, 공유 멈추기, 내 공유 목록(공유 관리 화면·한도 시트), 켜진 링크 모두 끄기. */
@RequiredArgsConstructor
@RestController
public class SharingManagementController implements SharingManagementApiSpec {

    private final ManageScheduleMembers manageMembers;
    private final StopSharing stopSharing;
    private final ListMySharing listMySharing;
    private final BlockLenses lenses;

    @Override
    @PatchMapping("/v1/schedules/{id}/members/{userId}")
    public ResponseEntity<Void> changeMemberRole(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @PathVariable UUID userId,
            @Valid @RequestBody ChangeMemberRoleRequest request) {
        manageMembers.changeRole(
                AuthenticatedUserId.of(accessToken), id, userId, request.role().toDomain());
        return ResponseEntity.noContent().build();
    }

    @Override
    @DeleteMapping("/v1/schedules/{id}/members/{userId}")
    public ResponseEntity<Void> removeMember(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id, @PathVariable UUID userId) {
        manageMembers.remove(AuthenticatedUserId.of(accessToken), id, userId);
        return ResponseEntity.noContent().build();
    }

    @Override
    @DeleteMapping("/v1/schedules/{id}/sharing")
    public ResponseEntity<Void> stopSharing(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        stopSharing.stop(AuthenticatedUserId.of(accessToken), id);
        return ResponseEntity.noContent().build();
    }

    @Override
    @GetMapping("/v1/me/sharing")
    public MySharingPageResponse mySharing(
            @AuthenticationPrincipal Jwt accessToken,
            @RequestParam(defaultValue = "OWNED") ListMySharing.Side side,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "5") int limit) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        return MySharingPageResponse.from(listMySharing.list(userId, side, cursor, limit), lenses.of(userId));
    }

    @Override
    @GetMapping("/v1/me/sharing/summary")
    public SharingSummaryResponse summary(@AuthenticationPrincipal Jwt accessToken) {
        SharingSummary summary = listMySharing.summary(AuthenticatedUserId.of(accessToken));
        return new SharingSummaryResponse(
                summary.ownedSchedules(), summary.receivedSchedules(), summary.liveLinks(), summary.members());
    }

    @Override
    @PostMapping("/v1/me/sharing/links/revoke-all")
    public RevokedLinksResponse revokeAllLinks(@AuthenticationPrincipal Jwt accessToken) {
        return new RevokedLinksResponse(listMySharing.revokeAllLinks(AuthenticatedUserId.of(accessToken)));
    }

    public record ChangeMemberRoleRequest(@NotNull LinkRole role) {}

    /** @param nextCursor 다음 페이지가 있으면 그 커서. 없으면 {@code null} */
    public record MySharingPageResponse(List<MySharedScheduleResponse> content, String nextCursor, boolean hasNext) {

        static MySharingPageResponse from(MySharingPage page, PeopleLens lens) {
            return new MySharingPageResponse(
                    page.content().stream()
                            .map(shared -> MySharedScheduleResponse.from(shared, lens))
                            .toList(),
                    page.nextCursor(),
                    page.hasNext());
        }
    }

    /**
     * 공유 목록의 한 줄.
     *
     * @param myRole 내 자리. 내가 공유한 쪽이면 {@code OWNER}
     * @param ownerName 공유한 사람의 닉네임 — 공유받은 쪽에만. 익명화된 사람이거나 차단 관계인 사람이면 비어 있다
     * @param ownerBlocked 공유한 사람이 내가 차단한 사람이다(차단할 때 그대로 두기로 한 일정)
     * @param memberCount 함께하는 사람 수(소유자 제외)
     * @param liveLinkCount 켜진 링크 수 — 내가 공유한 쪽에만 의미가 있고 공유받은 쪽은 0
     */
    public record MySharedScheduleResponse(
            UUID scheduleId,
            String title,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            boolean allDay,
            ScheduleRecurrence recurrence,
            List<Integer> recurrenceWeekdays,
            String myRole,
            String ownerName,
            boolean ownerBlocked,
            int memberCount,
            int liveLinkCount) {

        static MySharedScheduleResponse from(MySharedSchedule shared, PeopleLens lens) {
            Schedule schedule = shared.schedule();
            return new MySharedScheduleResponse(
                    schedule.id(),
                    schedule.title(),
                    schedule.startAt(),
                    schedule.endAt(),
                    schedule.allDay(),
                    schedule.recurrence(),
                    schedule.recurrenceWeekdays(),
                    shared.myRole().name(),
                    lens.name(schedule.userId(), shared.ownerName()),
                    lens.blocked(schedule.userId()),
                    shared.memberCount(),
                    shared.liveLinkCount());
        }
    }

    /**
     * @param ownedSchedules 내가 공유 중인 일정 수 — 공유 한도(limits.sharedSchedules)가 세는 수와 같다
     * @param receivedSchedules 공유받은 일정 수
     * @param liveLinks 내가 켜 둔 링크 수. 0이면 "켜진 링크 모두 끄기"를 감춘다
     * @param members 내가 공유한 일정에 함께하는 사람 수(일정마다 센 합)
     */
    public record SharingSummaryResponse(int ownedSchedules, int receivedSchedules, int liveLinks, int members) {}

    public record RevokedLinksResponse(int revoked) {}
}
