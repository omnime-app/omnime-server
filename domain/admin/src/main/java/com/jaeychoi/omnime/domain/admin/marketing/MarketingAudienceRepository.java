package com.jaeychoi.omnime.domain.admin.marketing;

import java.util.List;
import java.util.UUID;

/**
 * 광고성 푸시를 받을 <b>후보</b>. 살아 있는 계정이고, 푸시를 받을 기기가 있고, 시험 계정 여부가 맞는 사람이다.
 *
 * <p><b>받을지 말지는 여기서 정하지 않는다.</b> 수신 동의와 스위치의 판정은 발송과 같은 정책 하나({@link
 * MarketingConsent})가 한다. 구현은 같은 조건으로 미리 좁혀도 되지만 좁히기만 해야 한다 — 정책이 거절할 사람을
 * 들이면 안 되고, 들였더라도 정책이 다시 거른다.
 *
 * <p>시험 계정은 실제 발송에서 빠지고, 시험 발송은 시험 계정에게만 간다. 둘을 같은 질의의 갈래로 두는 이유는 그
 * 밖의 조건(기기, 탈퇴)이 같아야 하기 때문이다.
 */
public interface MarketingAudienceRepository {

    List<Candidate> candidates(boolean testAccounts);

    /** 후보 한 사람과 그 사람의 시간대. 시간대로 그 사람의 야간을 가린다. */
    record Candidate(UUID userId, String timezone) {}
}
