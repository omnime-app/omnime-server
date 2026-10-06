package com.jaeychoi.omnime.app.api.config;

import java.time.Duration;
import java.util.Base64;

import org.springframework.boot.context.properties.ConfigurationProperties;

import com.jaeychoi.omnime.domain.team.invite.InviteCodeDigest;

/**
 * 모임 설정({@code team}). 한도 숫자는 여기가 아니라 요금제({@code application-plan.yml})에 있다.
 *
 * @param invite 초대 링크·코드
 * @param lifecycle 끝나는 날·완전 삭제 정기 작업
 * @param scheduleRequests 답 없이 지난 모임 일정 응답을 닫는 정기 작업
 * @param timePolls 시간 투표 정기 작업(마감·닫기·확정해 주세요)
 */
@ConfigurationProperties(prefix = "team")
public record TeamProperties(
        Invite invite, Lifecycle lifecycle, ScheduleRequests scheduleRequests, TimePolls timePolls) {

    /**
     * @param interval 정기 작업 회차 사이의 쉼
     * @param batchSize 한 번에 읽어 볼 투표 수. 한 회차는 단계마다 남은 것을 이만큼씩 끝까지 훑는다
     */
    public record TimePolls(Duration interval, int batchSize) {}

    /**
     * @param interval 정기 작업 회차 사이의 쉼
     * @param batchSize 한 번에 읽어 볼 응답 줄 수. 한 회차는 남은 것을 이만큼씩 끝까지 훑는다
     */
    public record ScheduleRequests(Duration interval, int batchSize) {}

    /**
     * @param interval 정기 작업 회차 사이의 쉼
     * @param batchSize 한 회차에 단계마다 다룰 모임 수
     * @param endingNoticeLead 끝나는 날보다 이만큼 앞서 곧 끝남을 알린다
     */
    public record Lifecycle(Duration interval, int batchSize, Duration endingNoticeLead) {}

    /**
     * @param linkBaseUrl 초대 링크 주소의 앞부분. 뒤에 토큰이 붙는다
     * @param codeSecret 초대 코드를 찾는 HMAC 열쇠(Base64, 32바이트 이상). 비면 기동이 멈춘다. 틀린 코드 세기
     *     ({@code team.invite.code-attempts})는 그것을 쓰는 Redis 어댑터가 직접 읽는다
     */
    public record Invite(String linkBaseUrl, String codeSecret) {

        /** 열쇠를 찍지 않는다. */
        @Override
        public String toString() {
            return "Invite[linkBaseUrl=" + linkBaseUrl + "]";
        }
    }

    public String urlOf(String token) {
        return invite.linkBaseUrl() + token;
    }

    /**
     * 초대 코드 열쇠. 평문으로 물러나는 길을 두지 않는다 — 열쇠 없이 뜨면 그 뒤로 만든 코드는 열쇠를 넣는 순간 모두 못 찾는다.
     *
     * @throws IllegalStateException 열쇠가 비었거나 Base64가 아니거나 짧다
     */
    InviteCodeDigest inviteCodeDigest() {
        String secret = invite.codeSecret();
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException(
                    "team.invite.code-secret is required (OMNIME_TEAM_INVITE_CODE_SECRET, base64 of 32+ bytes)");
        }
        byte[] key;
        try {
            key = Base64.getDecoder().decode(secret.strip());
        } catch (IllegalArgumentException notBase64) {
            throw new IllegalStateException("team.invite.code-secret must be base64", notBase64);
        }
        if (key.length < InviteCodeDigest.MIN_SECRET_LENGTH) {
            throw new IllegalStateException(
                    "team.invite.code-secret must decode to at least " + InviteCodeDigest.MIN_SECRET_LENGTH + " bytes");
        }
        return new InviteCodeDigest(key);
    }
}
