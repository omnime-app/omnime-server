package com.jaeychoi.omnime.domain.admin.ops;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.AdminRole;

/**
 * 운영 채널에서 버튼을 누를 수 있는 관리자 한 명과 그 짝. 짝이 없으면 {@code channelUserRef}·{@code linkedAt}이 비어 있다.
 *
 * @param channelUserRef 운영 채널(지금은 Discord)의 사용자 id. 비밀값이 아니다 — 봇 토큰·웹훅 설정은 어디에도 싣지 않는다
 * @param linkedAt 지금의 짝을 맺은 때. 같은 id로 다시 맺으면 바뀌지 않는다
 */
public record OpsOperatorLink(UUID adminId, String email, AdminRole role, String channelUserRef, Instant linkedAt) {}
