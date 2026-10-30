package com.jaeychoi.omnime.app.api.controller;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Size;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jaeychoi.omnime.app.api.controller.spec.TeamInviteApiSpec;
import com.jaeychoi.omnime.domain.asset.AssetReadUrl;
import com.jaeychoi.omnime.domain.team.JoinPolicy;
import com.jaeychoi.omnime.domain.team.invite.GetTeamInvite;
import com.jaeychoi.omnime.domain.team.invite.OwnedTeamInvite;
import com.jaeychoi.omnime.domain.team.invite.RenewTeamInvite;
import com.jaeychoi.omnime.domain.team.invite.RevokeTeamInvite;
import com.jaeychoi.omnime.domain.team.join.InviteKey;
import com.jaeychoi.omnime.domain.team.join.JoinTeam;
import com.jaeychoi.omnime.domain.team.join.JoinedTeam;
import com.jaeychoi.omnime.domain.team.join.ResolveTeamInvite;
import com.jaeychoi.omnime.domain.team.join.TeamInvitePreview;

import lombok.RequiredArgsConstructor;

/**
 * 모임 초대 — 모임장이 보는 초대(주소·코드), 새로 만들기·끄기, 그리고 초대를 받은 사람의 미리보기·들어가기.
 *
 * <p><b>토큰·코드는 주소가 아니라 본문으로 받는다.</b> GET 경로에 두면 nginx 접근 로그에 남는다(일정 공유 링크와 같다). 초대를
 * 여는 것도 로그인한 사람만이다.
 */
@RequiredArgsConstructor
@RestController
public class TeamInviteController implements TeamInviteApiSpec {

    private final GetTeamInvite getTeamInvite;
    private final RenewTeamInvite renewTeamInvite;
    private final RevokeTeamInvite revokeTeamInvite;
    private final ResolveTeamInvite resolveTeamInvite;
    private final JoinTeam joinTeam;
    private final TeamLookups lookups;

    @Override
    @GetMapping("/v1/teams/{id}/invite")
    public TeamInviteResponse get(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        return TeamInviteResponse.from(getTeamInvite.get(AuthenticatedUserId.of(accessToken), id), lookups);
    }

    @Override
    @PostMapping("/v1/teams/{id}/invite")
    public TeamInviteResponse renew(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        return TeamInviteResponse.from(renewTeamInvite.renew(AuthenticatedUserId.of(accessToken), id), lookups);
    }

    @Override
    @DeleteMapping("/v1/teams/{id}/invite")
    public ResponseEntity<Void> revoke(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        revokeTeamInvite.revoke(AuthenticatedUserId.of(accessToken), id);
        return ResponseEntity.noContent().build();
    }

    @Override
    @PostMapping("/v1/team-invites/resolve")
    public TeamInvitePreviewResponse resolve(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody InviteKeyRequest request) {
        TeamInvitePreview preview = resolveTeamInvite.resolve(AuthenticatedUserId.of(accessToken), request.toKey());
        return TeamInvitePreviewResponse.from(preview, lookups);
    }

    @Override
    @PostMapping("/v1/team-invites/join")
    public JoinTeamResponse join(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody InviteKeyRequest request) {
        JoinedTeam joined = joinTeam.join(AuthenticatedUserId.of(accessToken), request.toKey());
        return new JoinTeamResponse(joined.teamId(), joined.outcome().name(), joined.requestId());
    }

    /**
     * 초대를 여는 열쇠. 링크·QR이면 {@code token}을, 손으로 적은 코드면 {@code code}를 — 둘 중 하나만 보낸다.
     *
     * @param token 링크·QR의 토큰(43자)
     * @param code 6자리 코드. 앞뒤 공백과 대소문자는 가리지 않는다. 틀린 코드는 사용자마다 10분에 10번까지
     */
    public record InviteKeyRequest(@Size(max = 128) String token, @Size(max = 32) String code) {

        @JsonIgnore
        @AssertTrue(message = "send exactly one of token and code")
        boolean isExactlyOneKey() {
            return (token == null || token.isBlank()) != (code == null || code.isBlank());
        }

        InviteKey toKey() {
            return token != null && !token.isBlank() ? InviteKey.token(token) : InviteKey.code(code);
        }

        @Override
        public String toString() {
            return "InviteKeyRequest(…)";
        }
    }

    /**
     * 모임장이 보는 초대. 모임마다 하나뿐이고 기간은 7일 고정이다.
     *
     * @param url 보낼 주소(QR도 이것). 앱이 있으면 앱이, 없으면 설치 안내 페이지가 열린다. {@code live}가 거짓이면 비어 있다
     * @param code 6자리 코드. {@code live}가 거짓이면 비어 있다
     * @param expiresAt 끝나는 때(만든 때 + 7일). 꺼진 초대도 그때의 기간을 싣는다
     * @param live 지금 쓸 수 있는가 — 꺼졌거나 기간이 지났거나 진행 중인 모임이 아니면 거짓
     * @param joinedCount 지금 멤버 중 이 초대(회차)로 들어온 수
     * @param seatsLeft 남은 자리(모임장의 요금제로 잰다)
     */
    public record TeamInviteResponse(
            String url,
            String code,
            OffsetDateTime issuedAt,
            OffsetDateTime expiresAt,
            boolean live,
            int joinedCount,
            int seatsLeft) {

        static TeamInviteResponse from(OwnedTeamInvite owned, TeamLookups lookups) {
            return new TeamInviteResponse(
                    owned.issued() == null
                            ? null
                            : lookups.inviteUrlOf(owned.issued().token()),
                    owned.issued() == null ? null : owned.issued().code(),
                    TeamController.utc(owned.invite().issuedAt()),
                    TeamController.utc(owned.invite().expiresAt()),
                    owned.live(),
                    owned.joinedCount(),
                    owned.seatsLeft());
        }
    }

    /**
     * 초대를 연 사람이 들어가기 전에 보는 모임. 막힌 경우도 200이다 — 화면이 모임 정보를 그대로 보여 주고 {@code blockedReason}으로
     * 까닭을 알린다.
     *
     * @param ownerId 모임장 — 미리보기에서 모임장을 차단·신고할 때 쓴다(신고는 이 초대의 {@code inviteToken}·{@code inviteCode}를 함께 싣는다)
     * @param ownerName 모임장의 닉네임. 익명화된 사람이면 비어 있다
     * @param ownerPhotoUrl 모임장의 프로필 사진 공개 주소. 사진이 없거나 탈퇴한 사람이면 비어 있다
     * @param maxMembers 이 모임의 멤버 자리 수(모임장 포함). 보는 사람이 아니라 <b>모임장의</b> 요금제로 잰다 — {@code TEAM_FULL}과
     *     같은 수다. 들어가기 화면이 "최대 N명"을 말한다
     * @param upcomingCount 멤버 모두에게 보낸 앞으로 일정 수(고른 멤버에게만 보낸 일정·숨긴 일정 제외, "앞으로"는 모임 일정 목록과 같은
     *     뜻). 수만 싣는다 — 제목·장소·시각은 멤버가 되어야 본다
     * @param myState {@code NONE}·{@code MEMBER}(이미 멤버 — 앱은 곧바로 모임을 연다)·{@code PENDING}(가입 신청 중)
     * @param blockedReason 들어갈 수 없는 까닭 — {@code TEAM_OWNER_BLOCKED}(내가 차단한 사람이 모임장, 차단을 풀어야 들어갈 수 있다)·
     *     {@code INVITE_GONE}·{@code TEAM_ENDED}·{@code DENIED}·{@code TEAM_FULL}·{@code TEAM_LIMIT}. 들어갈 수 있거나 이미 멤버·신청
     *     중이면 비어 있다. 모임장이 나를 차단했으면 미리보기 대신 404 {@code TEAM_INVITE_NOT_FOUND}다(없는 초대와 같다)
     */
    public record TeamInvitePreviewResponse(
            UUID teamId,
            String name,
            String description,
            String imageUrl,
            OffsetDateTime imageUrlExpiresAt,
            UUID ownerId,
            String ownerName,
            String ownerPhotoUrl,
            int memberCount,
            int maxMembers,
            OffsetDateTime endsAt,
            int upcomingCount,
            JoinPolicy joinPolicy,
            String myState,
            String blockedReason) {

        static TeamInvitePreviewResponse from(TeamInvitePreview preview, TeamLookups lookups) {
            Optional<AssetReadUrl> image = lookups.imageOf(preview.imageAssetId());
            Map<UUID, String> names = lookups.namesOf(List.of(preview.ownerId()));
            String ownerPhotoUrl = PeoplePhotos.urlOf(lookups.photosOf(List.of(preview.ownerId())), preview.ownerId());
            return new TeamInvitePreviewResponse(
                    preview.teamId(),
                    preview.name(),
                    preview.description(),
                    image.map(url -> url.url().toString()).orElse(null),
                    image.map(url -> TeamController.utc(url.expiresAt())).orElse(null),
                    preview.ownerId(),
                    names.get(preview.ownerId()),
                    ownerPhotoUrl,
                    preview.memberCount(),
                    preview.maxMembers(),
                    TeamController.utc(preview.endsAt()),
                    preview.upcomingCount(),
                    preview.joinPolicy(),
                    preview.myState().name(),
                    preview.blockedReason() == null
                            ? null
                            : preview.blockedReason().name());
        }
    }

    /**
     * @param outcome {@code JOINED}(바로 들어옴)·{@code REQUESTED}(가입 신청을 남김)·{@code ALREADY_MEMBER}·{@code ALREADY_REQUESTED}
     * @param requestId 신청을 남겼거나 이미 신청 중이면 그 신청(취소할 때 쓴다). 아니면 비어 있다
     */
    public record JoinTeamResponse(UUID teamId, String outcome, UUID requestId) {}
}
