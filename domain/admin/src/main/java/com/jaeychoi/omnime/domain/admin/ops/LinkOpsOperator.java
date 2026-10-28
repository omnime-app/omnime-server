package com.jaeychoi.omnime.domain.admin.ops;

import java.time.Clock;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.admin.Admin;
import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.AdminRepository;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;

import lombok.RequiredArgsConstructor;

/**
 * 관리자에게 운영 채널 사용자를 짝짓는다(OPERATOR 이상). 짝지은 사람이 운영 채널에서 누른 버튼은 이 관리자의 이름으로 실행되고 감사 로그에도
 * 이 관리자로 남는다 — 그래서 누가 누구를 짝지었는지가 {@code LINK_OPS_OPERATOR}로 남는다(detail에 운영 채널 사용자 id).
 *
 * <p>짝을 맺을 수 있는 것은 활성 OPERATOR·OWNER뿐이다. VIEWER나 정지된 관리자에게 맺어 두면 버튼은 어차피 먹지 않지만, 화면에 "연결됨"으로
 * 보여 운영자를 헷갈리게 한다.
 */
@RequiredArgsConstructor
public class LinkOpsOperator {

    static final String TARGET_TYPE = "admin";

    /** Discord 사용자 id(snowflake)는 17~20자리 숫자다. 이름이나 @멘션을 넣는 실수를 여기서 막는다. */
    private static final Pattern CHANNEL_USER_REF = Pattern.compile("[0-9]{17,20}");

    private final AdminRepository admins;
    private final OpsOperatorLinks links;
    private final RecordAdminAction audit;
    private final Clock clock;

    /**
     * @throws InvalidOpsOperatorException id 모양이 틀렸거나(400) 짝을 맺을 수 없는 관리자다(400)
     * @throws OpsAdminNotFoundException 그런 관리자가 없다(404)
     * @throws OpsChannelUserTakenException 그 운영 채널 사용자는 이미 다른 관리자의 짝이다(409)
     */
    @Transactional
    public OpsOperatorLink link(UUID actorId, UUID adminId, String channelUserRef, String ip) {
        String ref = channelUserRef == null ? "" : channelUserRef.strip();
        if (!CHANNEL_USER_REF.matcher(ref).matches()) {
            throw new InvalidOpsOperatorException(
                    InvalidOpsOperatorException.Reason.CHANNEL_USER_REF, "channelUserRef must be 17 to 20 digits");
        }
        Admin admin = admins.findById(adminId).orElseThrow(() -> new OpsAdminNotFoundException(adminId));
        if (!admin.isActive() || !admin.role().canOperate()) {
            throw new InvalidOpsOperatorException(
                    InvalidOpsOperatorException.Reason.NOT_ELIGIBLE,
                    "only an active OPERATOR or OWNER can be linked: " + adminId);
        }
        if (!links.link(adminId, ref, clock.instant())) {
            throw new OpsChannelUserTakenException();
        }
        audit.record(actorId, AdminAuditAction.LINK_OPS_OPERATOR, TARGET_TYPE, adminId, ip, "channelUserRef=" + ref);
        return links.find(adminId).orElseThrow(() -> new OpsAdminNotFoundException(adminId));
    }
}
