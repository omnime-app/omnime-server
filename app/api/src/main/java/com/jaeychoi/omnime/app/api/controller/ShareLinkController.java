package com.jaeychoi.omnime.app.api.controller;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.config.SharingProperties;
import com.jaeychoi.omnime.app.api.controller.spec.ShareLinkApiSpec;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenField;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.link.AcceptShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.AcceptedShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.CreateShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.EditShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.GetScheduleSharing;
import com.jaeychoi.omnime.domain.schedule.sharing.link.IssuedShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.PreviewShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.RevokeShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ScheduleSharing;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinkChange;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinkOptions;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinkPreview;
import com.jaeychoi.omnime.domain.schedule.sharing.link.SharedMember;
import com.jaeychoi.omnime.domain.schedule.sharing.link.SharingAllowance;

import lombok.RequiredArgsConstructor;

/**
 * 일정 초대 링크와 공유 화면.
 *
 * <p><b>토큰은 주소가 아니라 본문으로 받는다</b>({@code POST /v1/share-links/resolve}). GET 경로에 두면 nginx 접근 로그에
 * 남는다. 링크를 여는 것도 로그인한 사람만이다 — Omnime 사용자만 공유받는다.
 */
@RequiredArgsConstructor
@RestController
public class ShareLinkController implements ShareLinkApiSpec {

    private final CreateShareLink createShareLink;
    private final EditShareLink editShareLink;
    private final RevokeShareLink revokeShareLink;
    private final GetScheduleSharing getScheduleSharing;
    private final PreviewShareLink previewShareLink;
    private final AcceptShareLink acceptShareLink;
    private final SharingProperties sharing;
    private final PeoplePhotos photos;
    private final VisibleTextGuard guard;
    private final BlockLenses lenses;

    @Override
    @PostMapping("/v1/schedules/{id}/share-links")
    public ResponseEntity<ShareLinkResponse> create(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @Valid @RequestBody CreateShareLinkRequest request) {
        guard.requireShareableTitle(AuthenticatedUserId.of(accessToken), id);
        IssuedShareLink issued = createShareLink.create(AuthenticatedUserId.of(accessToken), id, request.toOptions());
        return ResponseEntity.status(HttpStatus.CREATED).body(ShareLinkResponse.from(issued, sharing));
    }

    @Override
    @PatchMapping("/v1/schedules/{id}/share-links/{linkId}")
    public ShareLinkResponse edit(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @PathVariable UUID linkId,
            @Valid @RequestBody EditShareLinkRequest request) {
        return ShareLinkResponse.from(
                editShareLink.edit(AuthenticatedUserId.of(accessToken), id, linkId, request.toChange()), sharing);
    }

    @Override
    @DeleteMapping("/v1/schedules/{id}/share-links/{linkId}")
    public ResponseEntity<Void> revoke(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id, @PathVariable UUID linkId) {
        revokeShareLink.revoke(AuthenticatedUserId.of(accessToken), id, linkId);
        return ResponseEntity.noContent().build();
    }

    @Override
    @GetMapping("/v1/schedules/{id}/sharing")
    public ScheduleSharingResponse sharing(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        ScheduleSharing found = getScheduleSharing.get(userId, id);
        return ScheduleSharingResponse.from(
                userId,
                found,
                sharing,
                photos.of(found.people().stream().map(SharedMember::userId).toList()),
                lenses.of(userId));
    }

    @Override
    @PostMapping("/v1/share-links/resolve")
    public ShareLinkPreviewResponse resolve(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody ShareTokenRequest request) {
        ShareLinkPreview preview = previewShareLink.preview(AuthenticatedUserId.of(accessToken), request.token());
        UUID owner = preview.schedule().userId();
        return ShareLinkPreviewResponse.from(preview, PeoplePhotos.urlOf(photos.of(List.of(owner)), owner));
    }

    @Override
    @PostMapping("/v1/share-links/accept")
    public AcceptShareLinkResponse accept(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody ShareTokenRequest request) {
        AcceptedShareLink accepted = acceptShareLink.accept(AuthenticatedUserId.of(accessToken), request.token());
        return new AcceptShareLinkResponse(
                accepted.scheduleId(), accepted.joined(), accepted.role().name());
    }

    /** 링크가 내어 주는 자리. 소유자 자리는 링크로 줄 수 없다. 고를 수 있는 것은 공유 화면의 {@code limits.shareRoles}다. */
    public enum LinkRole {
        EDITOR,
        /** 체크만 가능 — 완료·하위 작업 체크만 된다. */
        CHECKER,
        VIEWER;

        ScheduleRole toDomain() {
            return ScheduleRole.valueOf(name());
        }
    }

    /**
     * 새 링크. 비운 칸은 기본값이다(보기만 · 첫 기간 · 남은 자리 전부 · 이름 없음 · 전부 보여 줌).
     *
     * @param role 비우면 보기만 가능(VIEWER). {@code CHECKER}는 {@code limits.shareRoles}에 있을 때만
     * @param duration ISO-8601 기간(예: {@code PT1H}). 비우면 기본 기간(공유 화면의 {@code limits.shareDurations} 첫 값).
     *     {@code untilRevoked}와 함께 보내면 400
     * @param untilRevoked 참이면 끄기 전까지 켜 둔다({@code expiresAt}이 비어 있는 링크). {@code limits.untilRevoked}가 참일
     *     때만
     * @param seats 이 링크로 들어올 수 있는 사람 수. 1부터 이 일정의 남은 자리({@code limits.membersPerSchedule} − 함께하는 사람
     *     수)까지, 벗어나면 400 {@code SHARE_LINK_SEATS_OUT_OF_RANGE}. 비우면 일정 한도까지
     * @param label 보낸 곳의 이름("하객 단톡"). 앞뒤 공백을 떼고 30자까지, 비우거나 공백뿐이면 이름 없음
     * @param hiddenFields 이 링크로 들어온 사람에게 가릴 칸. {@code limits.hideFields}가 참일 때만 비어 있지 않을 수 있다
     */
    public record CreateShareLinkRequest(
            LinkRole role,
            Duration duration,
            Boolean untilRevoked,
            Integer seats,
            @Size(max = 200) String label,
            List<@NotNull HiddenField> hiddenFields) {

        ShareLinkOptions toOptions() {
            return new ShareLinkOptions(
                    role == null ? null : role.toDomain(),
                    duration,
                    Boolean.TRUE.equals(untilRevoked),
                    seats,
                    label,
                    HiddenFields.of(hiddenFields));
        }
    }

    /**
     * 켜진 링크 고치기. 비운 칸은 그대로 둔다. 바뀐 자리와 가릴 칸은 이제부터 들어오는 사람에게만 간다.
     *
     * @param role 비우면 그대로
     * @param label 비우면(null) 그대로, 빈 글이면 이름을 지운다
     * @param hiddenFields 비우면(null) 그대로, 빈 배열이면 전부 보여 준다
     * @param seats 비우면 그대로. 이 링크로 들어와 함께하는 사람 이상, 그 수 + 일정의 남은 자리 이하
     * @param allSeats 참이면 인원 제한을 풀어 일정 한도까지 받는다. seats와 함께 보내지 않는다
     * @param duration 비우면 그대로. 보내면 지금부터 다시 센다
     * @param untilRevoked 참이면 끄기 전까지. duration과 함께 보내지 않는다
     */
    public record EditShareLinkRequest(
            LinkRole role,
            @Size(max = 200) String label,
            List<@NotNull HiddenField> hiddenFields,
            Integer seats,
            Boolean allSeats,
            Duration duration,
            Boolean untilRevoked) {

        ShareLinkChange toChange() {
            return new ShareLinkChange(
                    role == null ? null : role.toDomain(),
                    label,
                    hiddenFields == null ? null : HiddenFields.of(hiddenFields),
                    seats,
                    Boolean.TRUE.equals(allSeats),
                    duration,
                    Boolean.TRUE.equals(untilRevoked));
        }
    }

    /** 토큰은 43자다. 넉넉히 받되 끝없이 받지는 않는다. */
    public record ShareTokenRequest(@NotBlank @Size(max = 128) String token) {}

    /**
     * @param url 보낼 주소. 앱이 있으면 앱이, 없으면 설치 안내 페이지가 열린다
     * @param role {@code VIEWER}·{@code EDITOR}·{@code CHECKER}
     * @param expiresAt 끝나는 때. 끄기 전까지 켜 두는 링크면 비어 있다
     * @param seats 이 링크로 들어올 수 있는 사람 수. 비어 있으면 일정 한도까지
     * @param joined 지금 함께하는 사람 중 이 링크로 들어온 수(나가거나 빠진 사람은 세지 않는다)
     * @param label 보낸 곳의 이름. 없으면 비어 있다
     * @param hiddenFields 이 링크로 들어온 사람에게 가리는 칸({@code MEMO}·{@code LOCATION}·{@code STEPS}). 없으면 빈 배열
     */
    public record ShareLinkResponse(
            UUID id,
            String url,
            String role,
            OffsetDateTime createdAt,
            OffsetDateTime expiresAt,
            Integer seats,
            int joined,
            String label,
            List<HiddenField> hiddenFields) {

        static ShareLinkResponse from(IssuedShareLink issued, SharingProperties sharing) {
            ShareLink link = issued.link();
            return new ShareLinkResponse(
                    link.id(),
                    sharing.urlOf(issued.token()),
                    link.role().name(),
                    utc(link.createdAt()),
                    link.expiresAt() == null ? null : utc(link.expiresAt()),
                    link.maxJoins(),
                    issued.joined(),
                    link.label(),
                    link.hidden().ordered());
        }
    }

    /**
     * 공유 화면. 소유자는 사람·켜진 링크·한도를, 함께하는 사람은 사람만 본다.
     *
     * @param myRole 내 자리({@code OWNER}·{@code EDITOR}·{@code CHECKER}·{@code VIEWER})
     * @param people 소유자가 맨 앞, 그다음 들어온 순
     * @param links 켜진 링크, 만든 순. 소유자가 아니면 {@code null}
     * @param limits 이 일정의 한도. 소유자가 아니면 {@code null}. 앱은 요금제를 모르고 이 숫자로만 그린다
     */
    public record ScheduleSharingResponse(
            String myRole, List<PersonResponse> people, List<ShareLinkResponse> links, LimitsResponse limits) {

        static ScheduleSharingResponse from(
                UUID userId,
                ScheduleSharing found,
                SharingProperties sharing,
                Map<UUID, String> photos,
                PeopleLens lens) {
            boolean owner = found.access().isOwner();
            return new ScheduleSharingResponse(
                    found.access().role().name(),
                    found.people().stream()
                            .map(person -> PersonResponse.from(person, userId, photos, lens))
                            .toList(),
                    owner
                            ? found.links().stream()
                                    .map(link -> ShareLinkResponse.from(link, sharing))
                                    .toList()
                            : null,
                    owner ? LimitsResponse.from(found.allowance()) : null);
        }
    }

    /**
     * @param name 닉네임 그대로. 익명화된 사람이거나 차단 관계인 사람이면 비어 있다
     * @param photoUrl 프로필 사진의 공개 주소. 사진이 없거나 탈퇴했거나 차단 관계인 사람이면 비어 있다
     * @param joinedAt 들어온 시각. 소유자는 비어 있다
     * @param me 나인가
     * @param joinedViaLabel 들어온 링크의 이름("하객 단톡으로 들어옴"). 소유자가 볼 때만 있고, 이름 없는 링크였거나 그 링크가
     *     지워졌으면 비어 있다
     * @param blocked 내가 차단한 사람이다(S7·S3) — 줄은 남고 이름·사진만 없다. 나를 차단한 사람은 거짓이고 이름·사진만 없다
     */
    public record PersonResponse(
            UUID userId,
            String name,
            String photoUrl,
            String role,
            OffsetDateTime joinedAt,
            boolean me,
            String joinedViaLabel,
            boolean blocked) {

        static PersonResponse from(SharedMember person, UUID userId, Map<UUID, String> photos, PeopleLens lens) {
            String photoUrl = PeoplePhotos.urlOf(photos, person.userId());
            return new PersonResponse(
                    person.userId(),
                    lens.name(person.userId(), person.nickname()),
                    lens.photo(person.userId(), photoUrl),
                    person.role().name(),
                    person.joinedAt() == null ? null : utc(person.joinedAt()),
                    person.userId().equals(userId),
                    person.joinedViaLabel(),
                    lens.blocked(person.userId()));
        }
    }

    /**
     * 소유자의 요금제가 허락하는 것. 앱은 요금제를 모르고 이 값으로만 그린다 — 허락되지 않은 옵션은 칸째 그리지 않는다.
     *
     * @param membersPerSchedule 함께할 수 있는 사람 수(소유자 제외)
     * @param activeSharePerSchedule 동시에 켜 둘 수 있는 공유(QR·링크) 수
     * @param shareDurations 고를 수 있는 링크 기간(ISO-8601). 첫 값이 기본이다
     * @param sharedSchedules 동시에 공유 중일 수 있는 일정 수
     * @param shareRoles 링크가 내어 줄 수 있는 자리(사람 자리 바꾸기도 같다). {@code VIEWER}는 늘 있다
     * @param hideFields 링크마다 가릴 칸(메모·장소·하위 작업)을 고를 수 있는가
     * @param untilRevoked 끄기 전까지 켜 두는 링크를 만들 수 있는가
     */
    public record LimitsResponse(
            int membersPerSchedule,
            int activeSharePerSchedule,
            List<String> shareDurations,
            int sharedSchedules,
            List<String> shareRoles,
            boolean hideFields,
            boolean untilRevoked) {

        static LimitsResponse from(SharingAllowance allowance) {
            return new LimitsResponse(
                    allowance.membersPerSchedule(),
                    allowance.activeSharePerSchedule(),
                    allowance.shareDurations().stream().map(Duration::toString).toList(),
                    allowance.sharedSchedules(),
                    allowance.shareRoles().stream().map(Enum::name).toList(),
                    allowance.hideFields(),
                    allowance.untilRevoked());
        }
    }

    /**
     * 링크를 연 사람이 참여 전에 보는 것. 메모는 싣지 않는다 — 참여한 뒤에 보인다({@code hasNotes}로 있는지만 알린다). 이 링크가
     * 가리는 칸은 미리보기에서도 없다 — 장소를 가리면 {@code location}이 비고, 메모를 가리면 {@code hasNotes}가 거짓이다.
     *
     * @param role 이 링크로 들어오면 받을 자리
     * @param alreadyMember 이미 함께하고 있다(소유자 포함) — 앱은 참여 대신 곧바로 일정을 연다
     * @param isOwner 링크를 연 사람이 소유자다
     * @param seats 자리. 다 찼어도 200이다 — 화면이 "다 찼어요"를 미리 보여 준다
     * @param expiresAt 링크가 끝나는 때. 끄기 전까지 켜 두는 링크면 비어 있다
     */
    public record ShareLinkPreviewResponse(
            UUID scheduleId,
            String title,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            boolean allDay,
            String timezone,
            String location,
            ScheduleRecurrence recurrence,
            /// 음력으로 고른 일정이면 그 음력 날. 양력 일정이면 없다.
            ScheduleController.LunarBody lunar,
            boolean hasNotes,
            SharedByResponse sharedBy,
            String role,
            boolean alreadyMember,
            boolean isOwner,
            SeatsResponse seats,
            OffsetDateTime expiresAt) {

        static ShareLinkPreviewResponse from(ShareLinkPreview preview, String ownerPhotoUrl) {
            Schedule schedule = preview.schedule();
            return new ShareLinkPreviewResponse(
                    schedule.id(),
                    schedule.title(),
                    schedule.startAt(),
                    schedule.endAt(),
                    schedule.allDay(),
                    schedule.timezone().getId(),
                    schedule.location(),
                    schedule.recurrence(),
                    ScheduleController.LunarBody.of(schedule.lunar()),
                    schedule.description() != null && !schedule.description().isBlank(),
                    new SharedByResponse(preview.ownerName(), ownerPhotoUrl),
                    preview.link().role().name(),
                    preview.myRole() != null,
                    preview.myRole() == ScheduleRole.OWNER,
                    SeatsResponse.from(preview),
                    preview.link().expiresAt() == null
                            ? null
                            : utc(preview.link().expiresAt()));
        }
    }

    /**
     * @param name 공유한 사람의 닉네임. 익명화된 사람이면 비어 있다
     * @param photoUrl 공유한 사람의 프로필 사진 공개 주소. 사진이 없거나 탈퇴한 사람이면 비어 있다
     */
    public record SharedByResponse(String name, String photoUrl) {}

    /**
     * 이 링크로 들어올 자리. 일정의 자리와 링크의 인원 중 <b>더 막히는 쪽</b>을 싣는다 — 옛 앱은 {@code used}·{@code limit}만
     * 보고 "다 찼어요"를 그린다.
     *
     * @param used 함께하는 사람 수(소유자 제외). 링크의 인원이 더 막으면 이 링크로 들어온 수
     * @param limit 함께할 수 있는 사람 수. 링크의 인원이 더 막으면 그 인원
     * @param left 더 들어올 수 있는 사람 수 — 일정의 남은 자리와 링크의 남은 자리 중 작은 것
     */
    public record SeatsResponse(int used, int limit, int left) {

        static SeatsResponse from(ShareLinkPreview preview) {
            if (preview.limitedByLink()) {
                return new SeatsResponse(preview.linkJoined(), preview.link().maxJoins(), preview.seatsLeft());
            }
            return new SeatsResponse(preview.seatsUsed(), preview.seatsLimit(), preview.seatsLeft());
        }
    }

    /**
     * @param joined 이번에 새로 들어왔는가. 이미 함께하던 사람(소유자 포함)은 거짓이고 자리는 그대로다
     * @param role 지금 내 자리
     */
    public record AcceptShareLinkResponse(UUID scheduleId, boolean joined, String role) {}

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
