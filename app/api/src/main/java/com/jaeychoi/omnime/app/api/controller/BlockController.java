package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.BlockApiSpec;
import com.jaeychoi.omnime.domain.moderation.block.BlockChoices;
import com.jaeychoi.omnime.domain.moderation.block.BlockPreview;
import com.jaeychoi.omnime.domain.moderation.block.BlockUser;
import com.jaeychoi.omnime.domain.moderation.block.BlockedTeam;
import com.jaeychoi.omnime.domain.moderation.block.ListBlockedUsers;
import com.jaeychoi.omnime.domain.moderation.block.PreviewBlock;
import com.jaeychoi.omnime.domain.moderation.block.SharedEvent;
import com.jaeychoi.omnime.domain.moderation.block.UnblockUser;
import com.jaeychoi.omnime.domain.moderation.block.UserBlock;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;

import lombok.RequiredArgsConstructor;

/**
 * 사용자 차단(기획 2026-10-08 차단 케이스 정리) — 차단한 사용자 목록, 차단 확인 시트, 차단하기, 풀기. 효과는 양쪽에 같이 걸리고(P1) 상대에게는
 * 무엇도 알리지 않는다(P5). 가리는 일은 서버가 한다 — 목록·상세·알림이 차단 관계를 보고 거른다.
 */
@RequiredArgsConstructor
@RestController
public class BlockController implements BlockApiSpec {

    private final ListBlockedUsers listBlockedUsers;
    private final PreviewBlock previewBlock;
    private final BlockUser blockUser;
    private final UnblockUser unblockUser;
    private final ScheduleMembers names;
    private final PeoplePhotos photos;

    @Override
    @GetMapping("/v1/me/blocks")
    public BlockedUsersResponse list(@AuthenticationPrincipal Jwt accessToken) {
        List<UserBlock> blocks = listBlockedUsers.list(AuthenticatedUserId.of(accessToken));
        List<UUID> people = blocks.stream().map(UserBlock::blockedId).toList();
        Map<UUID, String> nicknames = names.nicknamesOf(people);
        Map<UUID, String> photoUrls = photos.of(people);
        return new BlockedUsersResponse(blocks.stream()
                .map(block -> BlockedUserResponse.of(block, nicknames, photoUrls))
                .toList());
    }

    @Override
    @GetMapping("/v1/me/blocks/preview")
    public BlockPreviewResponse preview(@AuthenticationPrincipal Jwt accessToken, @RequestParam UUID userId) {
        BlockPreview preview = previewBlock.preview(AuthenticatedUserId.of(accessToken), userId);
        return BlockPreviewResponse.of(
                userId,
                names.nicknamesOf(List.of(userId)).get(userId),
                PeoplePhotos.urlOf(photos.of(List.of(userId)), userId),
                preview);
    }

    @Override
    @PostMapping("/v1/me/blocks")
    public ResponseEntity<BlockedUserResponse> block(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody BlockRequest request) {
        UserBlock block = blockUser.block(AuthenticatedUserId.of(accessToken), request.userId(), request.toChoices());
        UUID them = block.blockedId();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(BlockedUserResponse.of(block, names.nicknamesOf(List.of(them)), photos.of(List.of(them))));
    }

    @Override
    @DeleteMapping("/v1/me/blocks/{userId}")
    public ResponseEntity<Void> unblock(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID userId) {
        unblockUser.unblock(AuthenticatedUserId.of(accessToken), userId);
        return ResponseEntity.noContent().build();
    }

    /**
     * 차단하기. 고르지 않은 것은 그대로 남는다(B6) — 고른 것은 모두 확인 시트({@code GET /v1/me/blocks/preview})에 있던 것이어야 한다.
     *
     * @param kickFromTeamIds 상대를 내보낼 내 모임(시트의 teamsToKickFrom). 앱은 기본으로 모두 고른다(B4)
     * @param leaveTeamIds 내가 나갈 상대의 모임(시트의 teamsToLeave). 기본은 아무것도 고르지 않음
     * @param cancelAttendanceEventIds 내 참석을 취소할 상대의 일정(시트의 theirEvents)
     * @param removeFromEventIds 상대를 뺄 내 일정(시트의 myEvents)
     */
    public record BlockRequest(
            @NotNull UUID userId,
            @Size(max = 500) Set<@NotNull UUID> kickFromTeamIds,
            @Size(max = 500) Set<@NotNull UUID> leaveTeamIds,
            @Size(max = 2000) Set<@NotNull UUID> cancelAttendanceEventIds,
            @Size(max = 2000) Set<@NotNull UUID> removeFromEventIds) {

        BlockChoices toChoices() {
            return new BlockChoices(kickFromTeamIds, leaveTeamIds, cancelAttendanceEventIds, removeFromEventIds);
        }
    }

    public record BlockedUsersResponse(List<BlockedUserResponse> items) {}

    /**
     * 내가 차단한 사람 한 명.
     *
     * @param nickname 닉네임. 탈퇴 뒤 익명화된 사람이면 비어 있다
     * @param photoUrl 프로필 사진의 공개 주소. 없으면 비어 있다
     */
    public record BlockedUserResponse(UUID userId, String nickname, String photoUrl, OffsetDateTime blockedAt) {

        static BlockedUserResponse of(UserBlock block, Map<UUID, String> nicknames, Map<UUID, String> photos) {
            UUID them = block.blockedId();
            return new BlockedUserResponse(
                    them, nicknames.get(them), PeoplePhotos.urlOf(photos, them), utc(block.blockedAt()));
        }
    }

    /**
     * 차단 확인 시트. 함께하는 확정 일정이 없으면 두 일정 목록이 비어 있고 앱은 둘째 단계를 건너뛴다.
     *
     * @param teamsToKickFrom 내가 모임장이고 상대가 멤버인 모임(M1) — "모임에서도 내보내기"
     * @param teamsToLeave 상대가 모임장이고 내가 멤버인 모임(M2) — "이 모임의 일정 대부분이 보이지 않게 돼요" + "이 모임에서 나가기"
     * @param theirEvents 상대가 만들고 내가 참석 확정한 앞으로의 일정(모임 일정·공유 일정) — 고르면 내 참석을 취소한다
     * @param myEvents 내가 만들고 상대가 참석 확정한 앞으로의 일정 — 고르면 상대를 뺀다
     */
    public record BlockPreviewResponse(
            UUID userId,
            String nickname,
            String photoUrl,
            List<BlockTeamResponse> teamsToKickFrom,
            List<BlockTeamResponse> teamsToLeave,
            List<BlockEventResponse> theirEvents,
            List<BlockEventResponse> myEvents) {

        static BlockPreviewResponse of(UUID userId, String nickname, String photoUrl, BlockPreview preview) {
            return new BlockPreviewResponse(
                    userId,
                    nickname,
                    photoUrl,
                    preview.teamsToKickFrom().stream()
                            .map(BlockTeamResponse::of)
                            .toList(),
                    preview.teamsToLeave().stream().map(BlockTeamResponse::of).toList(),
                    preview.theirEvents().stream().map(BlockEventResponse::of).toList(),
                    preview.myEvents().stream().map(BlockEventResponse::of).toList());
        }
    }

    public record BlockTeamResponse(UUID teamId, String name) {

        static BlockTeamResponse of(BlockedTeam team) {
            return new BlockTeamResponse(team.teamId(), team.name());
        }
    }

    /**
     * 함께하는 확정 일정 한 줄. 반복 일정은 한 줄이고 고르면 앞으로의 회차 전부다.
     *
     * @param nextStartAt 아직 시작하지 않은 첫 회차의 시작(UTC)
     * @param remainingCount 앞으로 남은 회차 수 — 한 번뿐이면 1, 끝이 없는 반복이면 {@code null}("매주 수 · 러닝 · 앞으로 8회")
     * @param recurrence 반복 주기 — 일정 응답의 {@code recurrence}와 같다. 한 번뿐이면 {@code NONE}
     * @param recurrenceEndAt 반복이 끝나는 때(UTC). 끝이 없거나 한 번뿐이면 비어 있다
     * @param recurrenceWeekdays 매주 반복이 도는 요일(1=월 … 7=일) — 일정 응답과 같이, 비어 있으면 첫 회차의 요일이다. 매주가 아니면 빈
     *     배열
     * @param timezone 일정의 시간대 — 요일·날짜는 이것으로 읽는다
     * @param team 모임 일정이면 그 모임, 공유 일정이면 비어 있다
     */
    public record BlockEventResponse(
            UUID scheduleId,
            String title,
            OffsetDateTime nextStartAt,
            boolean allDay,
            boolean recurring,
            Integer remainingCount,
            ScheduleRecurrence recurrence,
            OffsetDateTime recurrenceEndAt,
            List<Integer> recurrenceWeekdays,
            String timezone,
            BlockTeamResponse team) {

        static BlockEventResponse of(SharedEvent event) {
            return new BlockEventResponse(
                    event.scheduleId(),
                    event.title(),
                    utc(event.nextStartAt()),
                    event.allDay(),
                    event.recurring(),
                    event.remainingCount(),
                    ScheduleRecurrence.valueOf(event.recurrence()),
                    utc(event.recurrenceEndAt()),
                    event.recurrenceWeekdays(),
                    event.timezone(),
                    event.teamId() == null ? null : new BlockTeamResponse(event.teamId(), event.teamName()));
        }
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}
