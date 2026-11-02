package com.jaeychoi.omnime.domain.admin.marketing;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 지금 보내면 받을 사람. 후보 가운데 <b>대상 좁히기 조건에 맞고, 자기 시간대가 야간이 아니고, 수신 동의와 마케팅 푸시가
 * 켜진</b> 사람이다. 좁히기는 더 빼기만 한다 — 동의하지 않은 사람이 좁히기로 들어오는 길은 없다.
 *
 * <p>받는 사람 수를 보여 주는 화면과 실제 보내기가 이 하나를 쓴다. 따로 세면 화면이 312명이라 해 놓고 다른 수에게
 * 보낸다 — 운영자가 숫자를 입력해 확인하는 두 번째 단계가 그 숫자를 믿고 있다.
 *
 * <p><b>시험 계정도 같은 판정을 지난다.</b> 시험 발송이라고 동의를 건너뛰지 않는다 — 시험 계정에도 실제 사람이
 * 쓰는 기기가 있고, 동의하지 않은 계정에는 시험이라도 광고가 가지 않는다(2026-10-02 결정).
 */
@RequiredArgsConstructor
public class FindMarketingRecipients {

    private final MarketingAudienceRepository audience;
    private final MarketingConsent consent;
    private final QuietHours quietHours;

    public List<UUID> at(Instant now, boolean testAccounts, MarketingAudienceFilter filter) {
        LocalDate today = LocalDate.ofInstant(now, ZoneOffset.UTC);
        return audience.candidates(testAccounts).stream()
                .filter(candidate -> filter.matches(candidate, today))
                .filter(candidate -> !quietHours.isQuietFor(now, candidate.timezone()))
                .map(MarketingAudienceRepository.Candidate::userId)
                .filter(consent::consents)
                .toList();
    }
}
