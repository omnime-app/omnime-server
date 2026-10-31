package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.MeApiSpec;
import com.jaeychoi.omnime.domain.billing.ResolveUserPlan;
import com.jaeychoi.omnime.domain.billing.purchase.ProductCatalog;
import com.jaeychoi.omnime.domain.integration.authorization.IntegrationQuota;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomQuota;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationQuota;
import com.jaeychoi.omnime.domain.roster.RosterLimits;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftBatchLimit;
import com.jaeychoi.omnime.domain.user.account.ChangeNickname;
import com.jaeychoi.omnime.domain.user.account.ChangeProfilePhoto;
import com.jaeychoi.omnime.domain.user.account.ChangeUserTimezone;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;
import com.jaeychoi.omnime.domain.user.account.UserProfile;
import com.jaeychoi.omnime.domain.user.account.WithdrawUser;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.withdrawal.WithdrawalFeedback;
import com.jaeychoi.omnime.domain.user.withdrawal.WithdrawalReason;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/me")
public class MeController implements MeApiSpec {

    private final GetUserProfile getUserProfile;
    private final ChangeNickname changeNickname;
    private final ChangeUserTimezone changeUserTimezone;
    private final WithdrawUser withdrawUser;
    private final InterpretationQuota interpretationQuota;
    private final IntegrationQuota integrationQuota;
    private final IntegrationRoomQuota integrationRoomQuota;
    private final ResolveUserPlan resolveUserPlan;
    private final ProductCatalog productCatalog;
    private final ChangeProfilePhoto changeProfilePhoto;
    private final PeoplePhotos photos;
    private final VisibleTextGuard guard;
    private final RosterLimits rosterLimits;
    private final ShiftBatchLimit shiftBatchLimit;

    @Override
    @GetMapping
    public MeResponse me(@AuthenticationPrincipal Jwt accessToken) {
        return response(getUserProfile.byId(AuthenticatedUserId.of(accessToken)));
    }

    /**
     * 내 사용량. <b>두 상한을 한 번에 준다</b> — 화면이 하나라서다. 나눠 부르면 두 번의 왕복 사이에
     * 값이 어긋나고, 사용자는 같은 화면 안에서 앞뒤가 다른 숫자를 본다.
     *
     * <p><b>초기화 시각은 서버가 계산해서 준다.</b> 앱이 "다음 달 1일"을 스스로 만들면 사용자의
     * 시간대와 어긋난다 — 상한을 세는 달의 경계를 아는 쪽은 서버다.
     *
     * <p>연동에는 초기화가 없다. 지금 붙어 있는 개수가 곧 조건이라 기다린다고 풀리지 않기 때문이고,
     * 그래서 응답에도 그 자리를 두지 않는다. 없는 필드가 화면이 잘못 말하는 것을 막는다.
     *
     * <p>방 수 상한은 연동마다 따로라 사용자 하나에 대한 "쓴 양"이 없다. 상한만 싣고, 연동마다 몇 개를
     * 골랐는지는 앱이 이미 가진 방 목록이 말한다.
     */
    @Override
    @GetMapping("/usage")
    public UsageResponse usage(@AuthenticationPrincipal Jwt accessToken) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        return new UsageResponse(
                new MonthlyInterpretationUsage(
                        interpretationQuota.used(userId),
                        interpretationQuota.limit(userId),
                        interpretationQuota.resetsAt(userId)),
                new IntegrationUsage(integrationQuota.used(userId), integrationQuota.limit(userId)),
                new IntegrationRoomUsage(integrationRoomQuota.limit(userId)));
    }

    /**
     * 내 요금제와 그 상한. <b>앱이 막는 상한</b>(음성 한 번의 길이)과 광고를 보일지를 여기서 읽는다 —
     * 요금제를 바꿀 때 앱을 새로 내지 않아도 따라오게 하려는 것이다.
     *
     * <p>사용량({@link #usage})과 나눈 이유는 바뀌는 빈도가 달라서다. 사용량은 해석할 때마다 바뀌고,
     * 요금제는 사거나 끝날 때만 바뀐다.
     *
     * <p>{@code purchasable}은 지금 팔고 있는 상품이 있는지다. 앱은 이것이 거짓이면 결제 화면을 그리지
     * 않는다 — 아직 파는 것이 없다.
     */
    @Override
    @GetMapping("/plan")
    public PlanResponse plan(@AuthenticationPrincipal Jwt accessToken) {
        return PlanResponse.from(
                resolveUserPlan.of(AuthenticatedUserId.of(accessToken)),
                productCatalog.purchasable(),
                rosterLimits,
                shiftBatchLimit);
    }

    @Override
    @PatchMapping("/nickname")
    public MeResponse changeNickname(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody ChangeNicknameRequest request) {
        guard.require("nickname", request.nickname());
        return response(changeNickname.changeNickname(AuthenticatedUserId.of(accessToken), request.nickname()));
    }

    @Override
    @PatchMapping("/timezone")
    public MeResponse changeTimezone(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody ChangeTimezoneRequest request) {
        return response(changeUserTimezone.changeTimezone(AuthenticatedUserId.of(accessToken), request.timezone()));
    }

    @Override
    @PutMapping("/profile-photo")
    public MeResponse changeProfilePhoto(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody ChangeProfilePhotoRequest request) {
        return response(changeProfilePhoto.change(AuthenticatedUserId.of(accessToken), request.objectKey()));
    }

    @Override
    @DeleteMapping("/profile-photo")
    public ResponseEntity<Void> deleteProfilePhoto(@AuthenticationPrincipal Jwt accessToken) {
        changeProfilePhoto.clear(AuthenticatedUserId.of(accessToken));
        return ResponseEntity.noContent().build();
    }

    /**
     * 본문은 선택이다. 1.11.0 앱은 본문 없이 부르고, 그 사람들도 탈퇴할 수 있어야 한다 — 본문이 없으면 전과 같이 탈퇴하고 사유는 남기지
     * 않는다.
     */
    @Override
    @DeleteMapping
    public ResponseEntity<Void> withdraw(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody(required = false) WithdrawRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        if (request == null) {
            withdrawUser.withdraw(userId);
        } else {
            withdrawUser.withdraw(userId, WithdrawalFeedback.of(request.reason(), request.detail()));
        }
        return ResponseEntity.noContent().build();
    }

    private MeResponse response(UserProfile profile) {
        return MeResponse.from(profile, photos.ofAsset(profile.user().profilePhotoAssetId()));
    }

    public record UsageResponse(
            MonthlyInterpretationUsage monthlyInterpretations,
            IntegrationUsage integrations,
            IntegrationRoomUsage integrationRooms) {}

    /** 달마다 스스로 풀리는 상한. {@code resetsAt}이 있는 이유가 그것이다. */
    public record MonthlyInterpretationUsage(long used, int limit, Instant resetsAt) {}

    /** 지금 이 순간의 상태. 초기화가 없으므로 시각도 없다. */
    public record IntegrationUsage(int used, int limit) {}

    /** 연동 하나가 고를 수 있는 방 수. 연동마다 따로 세므로 사용자 단위의 {@code used}가 없다. */
    public record IntegrationRoomUsage(int limit) {}

    /**
     * {@code email}은 제공자가 주지 않았으면 비어 있다.
     *
     * @param profilePhotoUrl 프로필 사진의 공개 주소. 만료가 없다. 사진이 없으면 비어 있다
     */
    public record MeResponse(
            UUID id, String nickname, String timezone, String email, SocialProvider provider, String profilePhotoUrl) {

        static MeResponse from(UserProfile profile, Optional<String> photoUrl) {
            return new MeResponse(
                    profile.user().id(),
                    profile.user().nickname().value(),
                    profile.user().timezone().getId(),
                    profile.email(),
                    profile.provider(),
                    photoUrl.orElse(null));
        }
    }

    /** @param objectKey {@code POST /v1/assets/upload-url}(PROFILE_PHOTO)이 준 객체 키 */
    public record ChangeProfilePhotoRequest(@NotBlank @Size(max = 512) String objectKey) {}

    /**
     * @param reason 탈퇴 사유. 본문을 보냈으면 반드시 있어야 한다
     * @param detail 사유가 OTHER일 때만 남는다. 앞뒤 공백을 걷어 200자까지, 비었으면 없는 것으로 본다. 다른 사유면 버린다
     */
    public record WithdrawRequest(@NotNull WithdrawalReason reason, String detail) {}

    public record ChangeNicknameRequest(@NotBlank @Size(max = 50) String nickname) {}

    /** IANA 식별자. 길이 상한은 가장 긴 식별자(America/Argentina/ComodRivadavia, 30자)보다 넉넉하게 둔다. */
    public record ChangeTimezoneRequest(@NotBlank @Size(max = 64) String timezone) {}
}
