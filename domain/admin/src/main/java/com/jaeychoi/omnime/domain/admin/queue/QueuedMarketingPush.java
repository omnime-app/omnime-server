package com.jaeychoi.omnime.domain.admin.queue;

import java.time.Instant;
import java.util.UUID;

/**
 * 아직 다 보내지 못한 마케팅 푸시 하나. 받는 사람 한 명씩이 아니라 <b>보내기(캠페인)마다 한 줄</b>이다 — 받는 사람 줄에는 회원 id뿐이라 한 명씩
 * 늘어놓아도 운영자가 할 일이 없고, 수만 줄이 될 수 있다.
 *
 * @param campaignStatus 보내기의 상태
 * @param test 시험 보내기인가
 * @param pending 아직 집지 않은 받는 사람 수
 * @param claimed 워커가 집고 아직 끝내지 않은 수
 * @param claimStale 정해진 시간({@code admin.marketing-push.claim-timeout})보다 오래 쥐고 있는 수
 * @param oldestClaimedAt 집고 아직 끝내지 않은 것 가운데 가장 먼저 집은 때
 */
public record QueuedMarketingPush(
        UUID campaignId,
        String campaignStatus,
        boolean test,
        Instant campaignCreatedAt,
        long pending,
        long claimed,
        long claimStale,
        Instant oldestClaimedAt) {}
