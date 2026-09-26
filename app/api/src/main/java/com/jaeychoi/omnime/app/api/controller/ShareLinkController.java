package com.jaeychoi.omnime.app.api.controller;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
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
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.link.AcceptShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.AcceptedShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ChangeShareLinkRole;
import com.jaeychoi.omnime.domain.schedule.sharing.link.CreateShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.GetScheduleSharing;
import com.jaeychoi.omnime.domain.schedule.sharing.link.IssuedShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.PreviewShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.RevokeShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ScheduleSharing;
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
    private final ChangeShareLinkRole changeShareLinkRole;
    private final RevokeShareLink revokeShareLink;
    private final GetScheduleSharing getScheduleSharing;
    private final PreviewShareLink previewShareLink;
    private final AcceptShareLink acceptShareLink;
    private final SharingProperties sharing;

    /** 공유 버튼. 켜진 링크가 있으면 그것을, 없으면 기본값으로 만들어 돌려준다 — 여러 번 눌러도 링크가 늘지 않는다. */
    @Override
    @PostMapping("/v1/schedules/{id}/share")
    public ShareLinkResponse share(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        return ShareLinkResponse.from(createShareLink.share(AuthenticatedUserId.of(accessToken), id), sharing);
    }

    @Override
    @PostMapping("/v1/schedules/{id}/share-links")
    public ResponseEntity<ShareLinkResponse> create(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @Valid @RequestBody CreateShareLinkRequest request) {
        IssuedShareLink issued = createShareLink.create(
                AuthenticatedUserId.of(accessToken),
                id,
                request.role() == null ? null : request.role().toDomain(),
                request.duration());
        return ResponseEntity.status(HttpStatus.CREATED).body(ShareLinkResponse.from(issued, sharing));
    }

    @Override
    @PatchMapping("/v1/schedules/{id}/share-links/{linkId}")
    public ShareLinkResponse changeRole(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @PathVariable UUID linkId,
            @Valid @RequestBody ChangeShareLinkRoleRequest request) {
        return ShareLinkResponse.from(
                changeShareLinkRole.change(
                        AuthenticatedUserId.of(accessToken),
                        id,
                        linkId,
                        request.role().toDomain()),
                sharing);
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
        return ScheduleSharingResponse.from(userId, getScheduleSharing.get(userId, id), sharing);
    }

    @Override
    @PostMapping("/v1/share-links/resolve")
    public ShareLinkPreviewResponse resolve(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody ShareTokenRequest request) {
        return ShareLinkPreviewResponse.from(
                previewShareLink.preview(AuthenticatedUserId.of(accessToken), request.token()));
    }

    @Override
    @PostMapping("/v1/share-links/accept")
    public AcceptShareLinkResponse accept(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody ShareTokenRequest request) {
        AcceptedShareLink accepted = acceptShareLink.accept(AuthenticatedUserId.of(accessToken), request.token());
        return new AcceptShareLinkResponse(
                accepted.scheduleId(), accepted.joined(), accepted.role().name());
    }

    /** 링크가 내어 주는 자리. 소유자 자리는 링크로 줄 수 없다. */
    public enum LinkRole {
        EDITOR,
        VIEWER;

        ScheduleRole toDomain() {
            return ScheduleRole.valueOf(name());
        }
    }

    /**
     * @param role 비우면 보기만 가능(VIEWER)
     * @param duration ISO-8601 기간(예: {@code PT1H}). 비우면 기본 기간(공유 화면의 {@code limits.shareDurations} 첫 값)
     */
    public record CreateShareLinkRequest(LinkRole role, Duration duration) {}

    public record ChangeShareLinkRoleRequest(@NotNull LinkRole role) {}

    /** 토큰은 43자다. 넉넉히 받되 끝없이 받지는 않는다. */
    public record ShareTokenRequest(@NotBlank @Size(max = 128) String token) {}

    /**
     * @param url 보낼 주소. 앱이 있으면 앱이, 없으면 설치 안내 페이지가 열린다
     */
    public record ShareLinkResponse(
            UUID id, String url, String role, OffsetDateTime createdAt, OffsetDateTime expiresAt) {

        static ShareLinkResponse from(IssuedShareLink issued, SharingProperties sharing) {
            return new ShareLinkResponse(
                    issued.link().id(),
                    sharing.urlOf(issued.token()),
                    issued.link().role().name(),
                    utc(issued.link().createdAt()),
                    utc(issued.link().expiresAt()));
        }
    }

    /**
     * 공유 화면. 소유자는 사람·켜진 링크·한도를, 함께하는 사람은 사람만 본다.
     *
     * @param myRole 내 자리({@code OWNER}·{@code EDITOR}·{@code VIEWER})
     * @param people 소유자가 맨 앞, 그다음 들어온 순
     * @param links 켜진 링크, 만든 순. 소유자가 아니면 {@code null}
     * @param limits 이 일정의 한도. 소유자가 아니면 {@code null}. 앱은 요금제를 모르고 이 숫자로만 그린다
     */
    public record ScheduleSharingResponse(
            String myRole, List<PersonResponse> people, List<ShareLinkResponse> links, LimitsResponse limits) {

        static ScheduleSharingResponse from(UUID userId, ScheduleSharing found, SharingProperties sharing) {
            boolean owner = found.access().isOwner();
            return new ScheduleSharingResponse(
                    found.access().role().name(),
                    found.people().stream()
                            .map(person -> PersonResponse.from(person, userId))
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
     * @param name 닉네임 그대로. 익명화된 사람이면 비어 있다
     * @param joinedAt 들어온 시각. 소유자는 비어 있다
     * @param me 나인가
     */
    public record PersonResponse(UUID userId, String name, String role, OffsetDateTime joinedAt, boolean me) {

        static PersonResponse from(SharedMember person, UUID userId) {
            return new PersonResponse(
                    person.userId(),
                    person.nickname(),
                    person.role().name(),
                    person.joinedAt() == null ? null : utc(person.joinedAt()),
                    person.userId().equals(userId));
        }
    }

    /**
     * @param membersPerSchedule 함께할 수 있는 사람 수(소유자 제외)
     * @param activeSharePerSchedule 동시에 켜 둘 수 있는 공유(QR·링크) 수
     * @param shareDurations 고를 수 있는 링크 기간(ISO-8601). 첫 값이 기본이다
     * @param sharedSchedules 동시에 공유 중일 수 있는 일정 수
     */
    public record LimitsResponse(
            int membersPerSchedule, int activeSharePerSchedule, List<String> shareDurations, int sharedSchedules) {

        static LimitsResponse from(SharingAllowance allowance) {
            return new LimitsResponse(
                    allowance.membersPerSchedule(),
                    allowance.activeSharePerSchedule(),
                    allowance.shareDurations().stream().map(Duration::toString).toList(),
                    allowance.sharedSchedules());
        }
    }

    /**
     * 링크를 연 사람이 참여 전에 보는 것. 메모는 싣지 않는다 — 참여한 뒤에 보인다({@code hasNotes}로 있는지만 알린다).
     *
     * @param role 이 링크로 들어오면 받을 자리
     * @param alreadyMember 이미 함께하고 있다(소유자 포함) — 앱은 참여 대신 곧바로 일정을 연다
     * @param isOwner 링크를 연 사람이 소유자다
     * @param seats 자리. 다 찼어도 200이다 — 화면이 "다 찼어요"를 미리 보여 준다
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
            boolean hasNotes,
            SharedByResponse sharedBy,
            String role,
            boolean alreadyMember,
            boolean isOwner,
            SeatsResponse seats,
            OffsetDateTime expiresAt) {

        static ShareLinkPreviewResponse from(ShareLinkPreview preview) {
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
                    schedule.description() != null && !schedule.description().isBlank(),
                    new SharedByResponse(preview.ownerName()),
                    preview.link().role().name(),
                    preview.myRole() != null,
                    preview.myRole() == ScheduleRole.OWNER,
                    new SeatsResponse(preview.seatsUsed(), preview.seatsLimit()),
                    utc(preview.link().expiresAt()));
        }
    }

    /** @param name 공유한 사람의 닉네임. 익명화된 사람이면 비어 있다 */
    public record SharedByResponse(String name) {}

    /** @param used 함께하는 사람 수(소유자 제외) */
    public record SeatsResponse(int used, int limit) {}

    /**
     * @param joined 이번에 새로 들어왔는가. 이미 함께하던 사람(소유자 포함)은 거짓이고 자리는 그대로다
     * @param role 지금 내 자리
     */
    public record AcceptShareLinkResponse(UUID scheduleId, boolean joined, String role) {}

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
