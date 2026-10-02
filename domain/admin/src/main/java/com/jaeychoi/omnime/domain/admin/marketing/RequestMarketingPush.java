package com.jaeychoi.omnime.domain.admin.marketing;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;

import lombok.RequiredArgsConstructor;

/**
 * 광고성 푸시 보내기를 접수한다. <b>여기서는 보내지 않는다</b> — 받는 사람을 정해 적어 두기만 하고, 실제 발송은
 * {@link DeliverMarketingPushes}가 뒤에서 나눠 한다. 몇백 명에게 보내는 동안 요청이 붙잡혀 있으면 안 되고, APNs를
 * 부르는 동안 트랜잭션을 열어 두면 안 된다.
 *
 * <p>막는 순서가 뜻이 있다.
 *
 * <ol>
 *   <li><b>같은 열쇠면 이미 접수한 것을 돌려준다.</b> 응답을 못 받은 화면이 다시 눌러도 두 번 나가지 않는다. 이것이
 *       맨 앞인 이유는, 다시 누른 순간 야간이 됐거나 수가 바뀌었다고 거절하면 운영자는 처음 것이 나갔는지 알 수 없기
 *       때문이다.
 *   <li>문구 — 비었거나 길면 400.
 *   <li>야간 — 운영 시간대 기준 오후 9시~오전 8시면 409 {@code QUIET_HOURS}. 시험 발송도 같다.
 *   <li>받는 사람 — 없으면 409 {@code NO_RECIPIENTS}, 운영자가 확인한 수와 다르면 409 {@code AUDIENCE_CHANGED}.
 *       확인한 수를 받는 이유는 "몇 명에게 나가는지 보고 눌렀다"를 서버가 확인하기 위해서다 — 화면을 열어 둔 사이 수가
 *       바뀌었으면 운영자가 본 숫자는 이미 틀렸다.
 * </ol>
 */
@RequiredArgsConstructor
public class RequestMarketingPush {

    /** 화면이 만드는 열쇠는 UUID 정도다. 상한은 표의 칸 길이다. */
    static final int IDEMPOTENCY_KEY_MAX_LENGTH = 100;

    static final String AUDIT_TARGET_TYPE = "marketing_push";

    private final MarketingCampaignRepository campaigns;
    private final FindMarketingRecipients recipients;
    private final QuietHours quietHours;
    private final RecordAdminAction audit;
    private final Clock clock;

    public MarketingCampaign request(
            UUID adminId,
            String title,
            String body,
            boolean test,
            long confirmCount,
            String idempotencyKey,
            String ip) {
        String key = checkedKey(idempotencyKey);
        var existing = campaigns.findByIdempotencyKey(key);
        if (existing.isPresent()) {
            return existing.get();
        }
        MarketingPushDraft draft = new MarketingPushDraft(title, body);
        Instant now = clock.instant();
        if (!quietHours.sendableAt(now)) {
            throw new MarketingPushRejectedException(
                    MarketingPushRejectedException.Reason.QUIET_HOURS,
                    0,
                    "marketing pushes are not sent between " + quietHours.start() + " and " + quietHours.end() + " "
                            + quietHours.operatorZone());
        }
        List<UUID> targets = recipients.at(now, test);
        if (targets.isEmpty()) {
            throw new MarketingPushRejectedException(
                    MarketingPushRejectedException.Reason.NO_RECIPIENTS, 0, "there is no one to send to");
        }
        if (targets.size() != confirmCount) {
            throw new MarketingPushRejectedException(
                    MarketingPushRejectedException.Reason.AUDIENCE_CHANGED,
                    targets.size(),
                    "the audience changed: confirmed " + confirmCount + " but now " + targets.size());
        }
        MarketingCampaign started = MarketingCampaign.start(draft, test, adminId, key, targets.size(), now);
        MarketingCampaign stored = campaigns.createIfAbsent(started, targets);
        if (stored.id().equals(started.id())) {
            audit.record(
                    adminId,
                    AdminAuditAction.SEND_MARKETING_PUSH,
                    AUDIT_TARGET_TYPE,
                    stored.id(),
                    ip,
                    "test=" + test + " targeted=" + targets.size());
        }
        return stored;
    }

    private static String checkedKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new InvalidMarketingPushException("IDEMPOTENCY_KEY_BLANK", "idempotencyKey must not be blank");
        }
        String key = idempotencyKey.strip();
        if (key.length() > IDEMPOTENCY_KEY_MAX_LENGTH) {
            throw new InvalidMarketingPushException(
                    "IDEMPOTENCY_KEY_TOO_LONG",
                    "idempotencyKey must be at most " + IDEMPOTENCY_KEY_MAX_LENGTH + " characters");
        }
        return key;
    }
}
