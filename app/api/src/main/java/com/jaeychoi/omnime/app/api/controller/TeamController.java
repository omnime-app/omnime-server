package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.TeamInviteController.TeamInviteResponse;
import com.jaeychoi.omnime.app.api.controller.spec.TeamApiSpec;
import com.jaeychoi.omnime.domain.asset.AssetReadUrl;
import com.jaeychoi.omnime.domain.team.EndPolicy;
import com.jaeychoi.omnime.domain.team.JoinPolicy;
import com.jaeychoi.omnime.domain.team.Team;
import com.jaeychoi.omnime.domain.team.TeamDraft;
import com.jaeychoi.omnime.domain.team.TeamMember;
import com.jaeychoi.omnime.domain.team.TeamVisibility;
import com.jaeychoi.omnime.domain.team.invite.GetTeamInvite;
import com.jaeychoi.omnime.domain.team.manage.CreateTeam;
import com.jaeychoi.omnime.domain.team.manage.CreatedTeam;
import com.jaeychoi.omnime.domain.team.manage.DeleteTeam;
import com.jaeychoi.omnime.domain.team.manage.EditTeam;
import com.jaeychoi.omnime.domain.team.manage.KickTeamMember;
import com.jaeychoi.omnime.domain.team.manage.LeavePreview;
import com.jaeychoi.omnime.domain.team.manage.LeaveTeam;
import com.jaeychoi.omnime.domain.team.manage.LeftTeam;
import com.jaeychoi.omnime.domain.team.manage.ListTeamMembers;
import com.jaeychoi.omnime.domain.team.manage.PreviewLeaveTeam;
import com.jaeychoi.omnime.domain.team.manage.RestoreTeam;
import com.jaeychoi.omnime.domain.team.manage.RestoredTeam;
import com.jaeychoi.omnime.domain.team.manage.TransferTeamOwnership;
import com.jaeychoi.omnime.domain.team.schedule.LeaveOutlook;
import com.jaeychoi.omnime.domain.team.schedule.TeamScheduleGlance;
import com.jaeychoi.omnime.domain.team.view.GetTeam;
import com.jaeychoi.omnime.domain.team.view.ListMyTeams;
import com.jaeychoi.omnime.domain.team.view.MyTeams;
import com.jaeychoi.omnime.domain.team.view.PendingTeamJoin;
import com.jaeychoi.omnime.domain.team.view.TeamDetail;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.RequiredArgsConstructor;

/**
 * 모임 — 만들기·목록·상세·고치기·삭제·되살리기·나가기, 멤버 목록·내보내기·모임장 넘기기.
 *
 * <p>멤버이 아니면 모임 자원은 404다(있는지도 알려 주지 않는다). 모임장만 하는 일을 멤버이 하면 403 {@code TEAM_OWNER_ONLY}.
 */
@RequiredArgsConstructor
@RestController
public class TeamController implements TeamApiSpec {

    /*
     * 본문 상한은 남용만 막는다. 이름·설명·색의 규칙(20자·100자·#RRGGBB·빈 이름)은 도메인이 보고 칸마다 코드를 싣는다 — 여기서
     * 작게 잡으면 그 코드 없이 400이 나가 앱이 칸마다 다른 문구를 보일 수 없다. 그래서 도메인 한도와 겹치지 않게 넉넉히 둔다.
     */
    private static final int MAX_NAME_BODY = 1000;
    private static final int MAX_DESCRIPTION_BODY = 5000;
    private static final int MAX_COLOR_BODY = 64;

    private final CreateTeam createTeam;
    private final ListMyTeams listMyTeams;
    private final GetTeam getTeam;
    private final EditTeam editTeam;
    private final DeleteTeam deleteTeam;
    private final RestoreTeam restoreTeam;
    private final LeaveTeam leaveTeam;
    private final PreviewLeaveTeam previewLeaveTeam;
    private final ListTeamMembers listTeamMembers;
    private final KickTeamMember kickTeamMember;
    private final TransferTeamOwnership transferTeamOwnership;
    private final GetTeamInvite getTeamInvite;
    private final TeamLookups lookups;
    private final VisibleTextGuard guard;
    private final BlockLenses lenses;

    @Override
    @PostMapping("/v1/teams")
    public ResponseEntity<CreateTeamResponse> create(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody CreateTeamRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        guard.require("name", request.name());
        guard.require("description", request.description());
        UUID imageAssetId =
                request.imageObjectKey() == null ? null : lookups.imageAssetIdOf(userId, request.imageObjectKey());
        CreatedTeam created = createTeam.create(userId, request.toDraft(imageAssetId));
        UUID teamId = created.team().id();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new CreateTeamResponse(
                        TeamResponse.from(getTeam.get(userId, teamId), lookups),
                        TeamInviteResponse.from(getTeamInvite.get(userId, teamId), lookups)));
    }

    @Override
    @GetMapping("/v1/teams")
    public MyTeamsResponse list(@AuthenticationPrincipal Jwt accessToken) {
        return MyTeamsResponse.from(listMyTeams.list(AuthenticatedUserId.of(accessToken)), lookups);
    }

    @Override
    @GetMapping("/v1/teams/{id}")
    public TeamResponse get(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        return TeamResponse.from(getTeam.get(AuthenticatedUserId.of(accessToken), id), lookups);
    }

    @Override
    @PatchMapping("/v1/teams/{id}")
    public TeamResponse edit(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @Valid @RequestBody EditTeamRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        guard.require("name", request.name());
        guard.require("description", request.description());
        Team current = getTeam.get(userId, id).team();
        UUID imageAssetId =
                request.imageObjectKey() == null ? null : lookups.imageAssetIdOf(userId, request.imageObjectKey());
        editTeam.edit(
                userId,
                id,
                request.version(),
                request.toDraft(current, imageAssetId),
                Boolean.TRUE.equals(request.acceptPendingRequests()));
        return TeamResponse.from(getTeam.get(userId, id), lookups);
    }

    @Override
    @DeleteMapping("/v1/teams/{id}")
    public TeamResponse delete(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        deleteTeam.delete(userId, id);
        return TeamResponse.from(getTeam.get(userId, id), lookups);
    }

    @Override
    @PostMapping("/v1/teams/{id}/restore")
    public RestoreTeamResponse restore(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        RestoredTeam restored = restoreTeam.restore(userId, id);
        Map<UUID, String> names = lookups.namesOf(restored.excludedMemberIds());
        Map<UUID, String> photos = lookups.photosOf(restored.excludedMemberIds());
        return new RestoreTeamResponse(
                TeamResponse.from(getTeam.get(userId, id), lookups),
                restored.excludedMemberIds().stream()
                        .map(member -> ExcludedMemberResponse.of(member, names, photos))
                        .toList());
    }

    @Override
    @PostMapping("/v1/teams/{id}/leave")
    public LeaveTeamResponse leave(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) LeaveTeamRequest request) {
        LeftTeam left = leaveTeam.leave(
                AuthenticatedUserId.of(accessToken), id, request == null ? Map.of() : request.managerBySchedule());
        return new LeaveTeamResponse(left.teamDeleted());
    }

    @Override
    @GetMapping("/v1/teams/{id}/leave-preview")
    public LeavePreviewResponse leavePreview(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        LeavePreview preview = previewLeaveTeam.preview(AuthenticatedUserId.of(accessToken), id);
        LeaveOutlook outlook = preview.outlook();
        List<UUID> candidates = outlook.needsManager().stream()
                .flatMap(handover -> handover.candidates().stream())
                .distinct()
                .toList();
        PeopleLens lens = lenses.of(AuthenticatedUserId.of(accessToken));
        Map<UUID, String> names = hide(lookups.namesOf(candidates), lens);
        Map<UUID, String> photos = hide(lookups.photosOf(candidates), lens);
        return new LeavePreviewResponse(
                preview.loneOwner(),
                outlook.schedulesLeavingCalendar(),
                outlook.needsManager().stream()
                        .map(handover -> new ManagerNeededResponse(
                                handover.scheduleId(),
                                handover.title(),
                                utc(handover.startAt()),
                                handover.candidates().stream()
                                        .map(candidate -> CandidateResponse.of(candidate, names, photos))
                                        .toList()))
                        .toList(),
                outlook.deletedOnLeave().stream()
                        .map(schedule -> new DeletedOnLeaveResponse(
                                schedule.scheduleId(), schedule.title(), utc(schedule.startAt())))
                        .toList(),
                outlook.autoHandedOver());
    }

    @Override
    @GetMapping("/v1/teams/{id}/members")
    public List<TeamMemberResponse> members(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        List<TeamMember> members = listTeamMembers.list(userId, id);
        List<UUID> people = members.stream().map(TeamMember::userId).toList();
        Map<UUID, String> names = lookups.namesOf(people);
        Map<UUID, String> photos = lookups.photosOf(people);
        PeopleLens lens = lenses.of(userId);
        return members.stream()
                .map(member -> TeamMemberResponse.from(member, names, photos, userId, lens))
                .toList();
    }

    @Override
    @DeleteMapping("/v1/teams/{id}/members/{userId}")
    public ResponseEntity<Void> kick(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id, @PathVariable UUID userId) {
        kickTeamMember.kick(AuthenticatedUserId.of(accessToken), id, userId);
        return ResponseEntity.noContent().build();
    }

    @Override
    @PutMapping("/v1/teams/{id}/owner")
    public ResponseEntity<Void> transferOwnership(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @Valid @RequestBody TransferOwnershipRequest request) {
        transferTeamOwnership.transfer(AuthenticatedUserId.of(accessToken), id, request.userId());
        return ResponseEntity.noContent().build();
    }

    /**
     * 새 모임. 이름은 앞뒤 공백을 떼고 20자까지, 설명은 100자까지(글자 수는 화면에 보이는 글자로 센다 — 👨‍👩‍👧·🇰🇷도 한 글자).
     * 공백·보이지 않는 글자만인 이름은 빈 이름이다. 칸 규칙은 모두 도메인이 보고 칸마다 코드를 싣는다.
     *
     * @param imageObjectKey 대표 사진 — {@code POST /v1/assets/upload-url}이 준 {@code objectKey}. 내 사진이 아니면 404
     * @param color 모임 색 {@code #RRGGBB}(일정 분류의 색과 같은 규칙, 대문자로 저장). 캘린더의 모임 칩과 모임 일정 색이 된다
     * @param visibility 비우면 {@code PRIVATE}. 지금은 저장만 하고 어디에도 쓰지 않는다
     * @param joinPolicy 비우면 {@code APPROVAL}(모임장이 받으면)
     * @param endsAt 끝나는 날. {@code endPolicy}와 함께 보내거나 함께 비운다. 지금보다 뒤여야 한다
     * @param endPolicy 끝나면 {@code ARCHIVE}(보기만) 또는 {@code DELETE}(삭제 대기)
     */
    public record CreateTeamRequest(
            // 필수지만 본문 검증으로 막지 않는다 — 비면 도메인이 TEAM_NAME_BLANK·TEAM_COLOR_INVALID로 답한다. 명세에만 필수로 적는다.
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @Size(max = MAX_NAME_BODY) String name,
            @Size(max = MAX_DESCRIPTION_BODY) String description,
            @Size(max = 512) String imageObjectKey,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "#FF8A00") @Size(max = MAX_COLOR_BODY)
                    String color,
            TeamVisibility visibility,
            JoinPolicy joinPolicy,
            OffsetDateTime endsAt,
            EndPolicy endPolicy) {

        TeamDraft toDraft(UUID imageAssetId) {
            return new TeamDraft(
                    name,
                    description,
                    imageAssetId,
                    color,
                    visibility,
                    joinPolicy,
                    endsAt == null ? null : endsAt.toInstant(),
                    endPolicy);
        }
    }

    /**
     * 모임 고치기(모임장만). 부분 수정이라 비운 칸({@code null})은 그대로 둔다. 비우는 수정은 {@code null}로 나타낼 수 없어 따로 받는다
     * — 설명은 빈 글({@code ""})을, 사진과 끝나는 날은 {@code clearImage}·{@code clearEnd}를 보낸다.
     *
     * @param version 앱이 읽은 모임의 {@code version}(상세 응답). 그 사이 바뀌었으면 409 {@code TEAM_CHANGED}
     * @param imageObjectKey 새 사진의 {@code objectKey}. {@code clearImage}가 참이면 무시한다
     * @param endsAt 새 끝나는 날. {@code endPolicy}만 바꿀 때는 지금 값을 함께 보내지 않아도 된다
     * @param acceptPendingRequests 들어오는 방식을 {@code APPROVAL}에서 {@code AUTO}로 바꾸며 참이면 기다리던 가입 신청을 신청한
     *     차례로 자리가 되는 만큼 받는다
     */
    public record EditTeamRequest(
            @NotNull Long version,
            @Size(max = MAX_NAME_BODY) String name,
            @Size(max = MAX_DESCRIPTION_BODY) String description,
            @Size(max = 512) String imageObjectKey,
            boolean clearImage,
            @Size(max = MAX_COLOR_BODY) String color,
            TeamVisibility visibility,
            JoinPolicy joinPolicy,
            OffsetDateTime endsAt,
            EndPolicy endPolicy,
            boolean clearEnd,
            Boolean acceptPendingRequests) {

        TeamDraft toDraft(Team current, UUID newImageAssetId) {
            UUID image = clearImage ? null : newImageAssetId != null ? newImageAssetId : current.imageAssetId();
            Instant ends = clearEnd ? null : endsAt != null ? endsAt.toInstant() : current.endsAt();
            EndPolicy policy = clearEnd ? null : endPolicy != null ? endPolicy : current.endPolicy();
            return new TeamDraft(
                    name != null ? name : current.name(),
                    description != null ? description : current.description(),
                    image,
                    color != null ? color : current.color(),
                    visibility != null ? visibility : current.visibility(),
                    joinPolicy != null ? joinPolicy : current.joinPolicy(),
                    ends,
                    policy);
        }
    }

    /**
     * @param managers 내가 만든 앞으로 일정마다 고른 새 관리자. 고를 일정이 없으면 비우거나 본문 없이 보낸다. 빠졌거나 후보가 아니면
     *     409 {@code TEAM_MANAGER_REQUIRED}
     */
    public record LeaveTeamRequest(@Size(max = 500) List<@NotNull @Valid ManagerChoice> managers) {

        Map<UUID, UUID> managerBySchedule() {
            Map<UUID, UUID> chosen = new HashMap<>();
            if (managers != null) {
                managers.forEach(choice -> chosen.put(choice.scheduleId(), choice.userId()));
            }
            return chosen;
        }
    }

    public record ManagerChoice(@NotNull UUID scheduleId, @NotNull UUID userId) {}

    /** @param userId 새 모임장. 이 모임의 멤버이어야 한다 */
    public record TransferOwnershipRequest(@NotNull UUID userId) {}

    /**
     * 모임 상세.
     *
     * @param imageUrl 대표 사진의 만료 주소. 사진이 없으면 비어 있다. {@code imageUrlExpiresAt}까지만 쓴다
     * @param status {@code ACTIVE}(진행)·{@code ARCHIVED}(끝남, 보기만)·{@code PENDING_DELETE}(삭제 대기, 모임장에게만 보인다)
     * @param purgeAt 삭제 대기면 완전히 지워지는 때(이때까지 되살릴 수 있다). 아니면 비어 있다
     * @param myRole {@code OWNER} 또는 {@code MEMBER}
     * @param memberCount 멤버 수(모임장 포함)
     * @param maxMembers 멤버 자리(모임장 포함). 모임장의 요금제로 잰다
     * @param pendingRequestCount 기다리는 가입 신청 수. 모임장에게만 있고 멤버에게는 비어 있다
     * @param nextSchedule 내 캘린더에 든 이 모임 일정의 다음 회차. 92일 안에 없으면 비어 있다({@link TeamSummaryResponse}와 같다)
     * @param pendingApplicationCount 내가 관리하는 이 모임 일정에 기다리는 참여 신청 수
     * @param version 고칠 때 그대로 돌려보낸다
     */
    public record TeamResponse(
            UUID id,
            String name,
            String description,
            String imageUrl,
            OffsetDateTime imageUrlExpiresAt,
            String color,
            TeamVisibility visibility,
            JoinPolicy joinPolicy,
            OffsetDateTime endsAt,
            EndPolicy endPolicy,
            String status,
            OffsetDateTime purgeAt,
            String myRole,
            int memberCount,
            int maxMembers,
            Integer pendingRequestCount,
            TeamNextScheduleResponse nextSchedule,
            int pendingApplicationCount,
            OffsetDateTime createdAt,
            long version) {

        static TeamResponse from(TeamDetail detail, TeamLookups lookups) {
            Team team = detail.team();
            Optional<AssetReadUrl> image = lookups.imageOf(team.imageAssetId());
            return new TeamResponse(
                    team.id(),
                    team.name(),
                    team.description(),
                    image.map(url -> url.url().toString()).orElse(null),
                    image.map(url -> utc(url.expiresAt())).orElse(null),
                    team.color(),
                    team.visibility(),
                    team.joinPolicy(),
                    utc(team.endsAt()),
                    team.endPolicy(),
                    team.status().name(),
                    utc(team.purgeAt()),
                    detail.myRole().name(),
                    detail.memberCount(),
                    detail.maxMembers(),
                    detail.isOwner() ? detail.pendingRequestCount() : null,
                    TeamNextScheduleResponse.from(detail.schedules()),
                    detail.schedules().pendingApplications(),
                    utc(team.createdAt()),
                    team.version());
        }
    }

    /** 만든 모임과 함께 만든 첫 초대(7일). */
    public record CreateTeamResponse(TeamResponse team, TeamInviteResponse invite) {}

    /**
     * 모임 화면.
     *
     * @param teams 내 모임. 삭제 대기 중인 모임은 내가 모임장일 때만 있고 그 줄에 {@code purgeAt}이 있다
     * @param requests 내가 남긴 기다리는 가입 신청
     * @param limits 내 모임 수와 한도 — 신청 중인 것도 센다
     */
    public record MyTeamsResponse(
            List<TeamSummaryResponse> teams, List<MyJoinRequestResponse> requests, TeamLimitsResponse limits) {

        static MyTeamsResponse from(MyTeams mine, TeamLookups lookups) {
            return new MyTeamsResponse(
                    mine.teams().stream()
                            .map(detail -> TeamSummaryResponse.from(detail, lookups))
                            .toList(),
                    MyJoinRequestResponse.of(mine.requests(), lookups),
                    new TeamLimitsResponse(mine.maxTeams(), mine.used()));
        }
    }

    /**
     * 목록의 한 줄. 설명·공개 여부·끝나면은 상세에만 있다.
     *
     * @param nextSchedule 내 캘린더(내가 만들었거나 멤버인 일정, 기념일 포함)에 든 이 모임 일정 중 아직 끝나지 않은 가장 이른 회차 —
     *     진행 중인 회차도 든다. 반복은 회차 예외와 내가 빠진 회차를 따르고, 숨긴·취소한 일정은 빠진다. 92일 안에 없으면 비어 있다
     * @param pendingApplicationCount 내가 관리하는(만들었거나 넘겨받은) 이 모임 일정에 기다리는 참여 신청 수. 없으면 0
     */
    public record TeamSummaryResponse(
            UUID id,
            String name,
            String imageUrl,
            OffsetDateTime imageUrlExpiresAt,
            String color,
            String status,
            OffsetDateTime endsAt,
            OffsetDateTime purgeAt,
            String myRole,
            int memberCount,
            Integer pendingRequestCount,
            TeamNextScheduleResponse nextSchedule,
            int pendingApplicationCount) {

        static TeamSummaryResponse from(TeamDetail detail, TeamLookups lookups) {
            Team team = detail.team();
            Optional<AssetReadUrl> image = lookups.imageOf(team.imageAssetId());
            return new TeamSummaryResponse(
                    team.id(),
                    team.name(),
                    image.map(url -> url.url().toString()).orElse(null),
                    image.map(url -> utc(url.expiresAt())).orElse(null),
                    team.color(),
                    team.status().name(),
                    utc(team.endsAt()),
                    utc(team.purgeAt()),
                    detail.myRole().name(),
                    detail.memberCount(),
                    detail.isOwner() ? detail.pendingRequestCount() : null,
                    TeamNextScheduleResponse.from(detail.schedules()),
                    detail.schedules().pendingApplications());
        }
    }

    /**
     * 모임의 다음 일정 한 회차. 반복 일정이면 그 회차의 모습(옮긴 시각·바꾼 이름)이다. 상세는 {@code GET /v1/schedules/{scheduleId}}.
     *
     * @param endAt 이 회차의 끝. 끝이 없는 일정이면 시작과 같다
     * @param categoryType 일정의 성격({@code PLAIN}·{@code ANNIVERSARY} 등, 모임 일정의 categoryType과 같다)
     */
    public record TeamNextScheduleResponse(
            UUID scheduleId,
            String title,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            boolean allDay,
            String categoryType) {

        static TeamNextScheduleResponse from(TeamScheduleGlance glance) {
            return glance.next()
                    .map(next -> new TeamNextScheduleResponse(
                            next.scheduleId(),
                            next.title(),
                            utc(next.startAt()),
                            utc(next.endAt()),
                            next.allDay(),
                            next.categoryType()))
                    .orElse(null);
        }
    }

    /**
     * 내가 남긴 가입 신청 하나. 모임 정보는 초대 미리보기({@code POST /v1/team-invites/resolve})와 같은 뜻이다. 취소는
     * {@code DELETE /v1/team-join-requests/{requestId}}.
     *
     * @param description 모임 소개. 없으면 비어 있다
     * @param ownerName 모임장의 닉네임. 익명화된 사람이면 비어 있다
     * @param ownerPhotoUrl 모임장의 프로필 사진 공개 주소. 사진이 없거나 탈퇴한 사람이면 비어 있다
     * @param memberCount 멤버 수(모임장 포함). 가입 신청은 세지 않는다
     * @param endsAt 모임이 끝나는 때. 정하지 않았으면 비어 있다
     * @param upcomingCount 멤버 모두에게 보낸 앞으로 일정 수(고른 멤버에게만 보낸 일정·숨긴 일정 제외, "앞으로"는 모임 일정 목록과 같은
     *     뜻). 수만 싣는다 — 제목·장소·시각은 멤버가 되어야 본다
     * @param createdAt 신청한 때
     */
    public record MyJoinRequestResponse(
            UUID requestId,
            UUID teamId,
            String name,
            String description,
            String imageUrl,
            OffsetDateTime imageUrlExpiresAt,
            String color,
            String ownerName,
            String ownerPhotoUrl,
            int memberCount,
            OffsetDateTime endsAt,
            int upcomingCount,
            OffsetDateTime createdAt) {

        /** 모임장 이름·사진은 신청 수와 상관없이 한 번에 묻는다. */
        static List<MyJoinRequestResponse> of(List<PendingTeamJoin> pending, TeamLookups lookups) {
            if (pending.isEmpty()) {
                return List.of();
            }
            List<UUID> owners = pending.stream()
                    .map(join -> join.team().ownerId())
                    .distinct()
                    .toList();
            Map<UUID, String> names = lookups.namesOf(owners);
            Map<UUID, String> photos = lookups.photosOf(owners);
            return pending.stream()
                    .map(join -> from(join, lookups, names, photos))
                    .toList();
        }

        private static MyJoinRequestResponse from(
                PendingTeamJoin pending, TeamLookups lookups, Map<UUID, String> names, Map<UUID, String> photos) {
            Team team = pending.team().team();
            UUID ownerId = pending.team().ownerId();
            Optional<AssetReadUrl> image = lookups.imageOf(team.imageAssetId());
            String ownerPhotoUrl = PeoplePhotos.urlOf(photos, ownerId);
            return new MyJoinRequestResponse(
                    pending.request().id(),
                    team.id(),
                    team.name(),
                    team.description(),
                    image.map(url -> url.url().toString()).orElse(null),
                    image.map(url -> utc(url.expiresAt())).orElse(null),
                    team.color(),
                    names.get(ownerId),
                    ownerPhotoUrl,
                    pending.team().memberCount(),
                    utc(team.endsAt()),
                    pending.upcomingCount(),
                    utc(pending.request().createdAt()));
        }
    }

    /**
     * @param maxTeams 함께할 수 있는 모임 수(내 요금제)
     * @param used 지금 내 모임 수 — 진행·끝난 모임 + 진행 중인 모임에 남긴 신청. 삭제 대기는 세지 않는다
     */
    public record TeamLimitsResponse(int maxTeams, int used) {}

    /**
     * @param name 닉네임. 탈퇴·익명화된 사람이거나 차단 관계인 사람이면 비어 있다
     * @param photoUrl 프로필 사진의 공개 주소. 사진이 없거나 탈퇴했거나 차단 관계인 사람이면 비어 있다
     * @param role {@code OWNER} 또는 {@code MEMBER}
     * @param isMe 나인가
     * @param blocked 내가 차단한 사람이다(M3) — 줄과 멤버 수는 그대로이고 이름·사진만 없다. 나를 차단한 사람은 거짓이고 이름·사진만
     *     없다(탈퇴한 사람과 같다)
     */
    public record TeamMemberResponse(
            UUID userId,
            String name,
            String photoUrl,
            String role,
            OffsetDateTime joinedAt,
            boolean isMe,
            boolean blocked) {

        static TeamMemberResponse from(
                TeamMember member, Map<UUID, String> names, Map<UUID, String> photos, UUID me, PeopleLens lens) {
            String photoUrl = PeoplePhotos.urlOf(photos, member.userId());
            return new TeamMemberResponse(
                    member.userId(),
                    lens.name(member.userId(), names.get(member.userId())),
                    lens.photo(member.userId(), photoUrl),
                    member.role().name(),
                    utc(member.joinedAt()),
                    member.userId().equals(me),
                    lens.blocked(member.userId()));
        }
    }

    /**
     * @param name 닉네임. 익명화된 사람이면 비어 있다
     * @param photoUrl 프로필 사진의 공개 주소. 사진이 없거나 탈퇴한 사람이면 비어 있다
     */
    public record ExcludedMemberResponse(UUID userId, String name, String photoUrl) {

        static ExcludedMemberResponse of(UUID userId, Map<UUID, String> names, Map<UUID, String> photos) {
            String photoUrl = PeoplePhotos.urlOf(photos, userId);
            return new ExcludedMemberResponse(userId, names.get(userId), photoUrl);
        }
    }

    /**
     * @param excludedMembers 되살리면 모임 수 한도를 넘게 되어 돌아오지 못한 멤버. 초대로 다시 들어올 수 있다
     */
    public record RestoreTeamResponse(TeamResponse team, List<ExcludedMemberResponse> excludedMembers) {}

    /** @param teamDeleted 혼자 남은 모임장이 나가 모임이 삭제 대기가 되었다(7일 안에 되살릴 수 있다) */
    public record LeaveTeamResponse(boolean teamDeleted) {}

    /**
     * 나가기 전에 보여 줄 것(D7·D7c).
     *
     * @param loneOwner 혼자 남은 모임장 — 나가면 모임 삭제와 같다(7일 안에 되살릴 수 있다). 이때 나머지 칸은 비어 있다
     * @param schedulesLeavingCalendar 내 캘린더에서 사라지는 이 모임 일정 수(내가 만든 것·함께하는 것, 지난 것 포함)
     * @param needsManager 내가 만든 앞으로 일정 중 관리자를 골라야 하는 것. 나가기의 managers로 보낸다
     * @param deletedOnLeave 내가 만든 앞으로 일정 중 함께하는 사람이 없어 나가면 지워지는 것
     * @param autoHandedOver 내가 만든 지난 일정 중 가장 먼저 참여한 사람에게 저절로 넘어가는 수
     */
    public record LeavePreviewResponse(
            boolean loneOwner,
            int schedulesLeavingCalendar,
            List<ManagerNeededResponse> needsManager,
            List<DeletedOnLeaveResponse> deletedOnLeave,
            int autoHandedOver) {}

    /** @param candidates 관리자로 고를 수 있는 사람 — 그 일정의 참여자, 들어온 차례 */
    public record ManagerNeededResponse(
            UUID scheduleId, String title, OffsetDateTime startAt, List<CandidateResponse> candidates) {}

    /**
     * @param name 닉네임. 탈퇴·익명화된 사람은 비어 있다
     * @param photoUrl 프로필 사진의 공개 주소. 사진이 없거나 탈퇴한 사람이면 비어 있다
     */
    public record CandidateResponse(UUID userId, String name, String photoUrl) {

        static CandidateResponse of(UUID userId, Map<UUID, String> names, Map<UUID, String> photos) {
            String photoUrl = PeoplePhotos.urlOf(photos, userId);
            return new CandidateResponse(userId, names.get(userId), photoUrl);
        }
    }

    public record DeletedOnLeaveResponse(UUID scheduleId, String title, OffsetDateTime startAt) {}

    /** 차단 관계인 사람의 이름·사진을 뺀다 — 관리자 후보는 줄이 남고 이름만 없다. */
    private static Map<UUID, String> hide(Map<UUID, String> byUser, PeopleLens lens) {
        Map<UUID, String> shown = new HashMap<>(byUser);
        shown.keySet().removeIf(userId -> lens.name(userId, "") == null);
        return shown;
    }

    static OffsetDateTime utc(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}
