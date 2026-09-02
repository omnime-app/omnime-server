package com.jaeychoi.omnime.support.common;

import java.util.UUID;

/**
 * 이 사용자의 한도가 지금 어느 구간에 있는지.
 *
 * <p><b>사람마다 다를 수 있다.</b> 지금은 모두가 같은 달력의 달을 보지만, 구독이 들어오면 구간은
 * 결제일에 걸린다 — 1일에 결제한 사람과 2일에 결제한 사람의 "이번 달"이 다르다. 그때 바뀌는 것은 이
 * 구현 하나이고, 세는 쿼리({@code charged_at >= startsAt})도 화면도 그대로다.
 *
 * <p>결제 구간을 계산해서는 안 된다. 스토어 구독의 갱신 시각은 App Store와 Play가 정하는 값이므로
 * 우리가 더해 만든 날짜와 어긋날 수 있다 — 그때는 영수증이 준 만료 시각을 <b>읽어서</b> 구간으로 삼는다.
 */
public interface QuotaPeriods {

    QuotaPeriod of(UUID userId);
}
