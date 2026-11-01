package com.jaeychoi.omnime.domain.admin.registration;

import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.LabelCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/**
 * 기간 안에 지운 일정(지움 표시 {@code schedules.deleted_at}이 기간 안). 묶음 숫자뿐이다 — 사람·일정 줄과 제목은 싣지 않는다. 되살린
 * 일정은 표시가 지워져 세지 않는다.
 *
 * @param total 지운 일정 수
 * @param omni 그중 Omni(AI)가 만든 일정(출처 {@code AI}) 수
 * @param omniShare {@code omni / total}. 지운 것이 없으면 0
 * @param byVia 어떻게 지웠나({@code deleted_via}: APP·PROPOSAL·SYNC·TEAM·TEAM_DELETED·ROSTER)별 수와 그중 Omni가 만든 수. 많은 것부터
 * @param byActor 누가 지웠나 — OWNER(주인)·OTHER(주인 아닌 사람, 모임 멤버 등)·SERVER(사람 없이 서버가: 동기화·모임 정리 등). 셋 다 자리를
 *     지킨다
 * @param byOrigin 만든 길(MANUAL·AI·CALENDAR_DEVICE·CALENDAR_SERVER)별 수. 넷 다 자리를 지킨다
 * @param ages 만든 지 얼마 만에 지웠나. 칸은 {@link DeletionAge#BUCKETS} 순서이고 빈 칸도 0으로 자리를 지킨다
 * @param medianAgeMinutes 만든 때부터 지운 때까지의 가운데 값(분). 지운 것이 없으면 비어 있다
 * @param omniMedianAgeMinutes Omni가 만든 일정만의 가운데 값(분). 없으면 비어 있다
 */
public record DeletedSchedules(
        MetricWindow window,
        long total,
        long omni,
        double omniShare,
        List<DeletedVia> byVia,
        List<LabelCount> byActor,
        List<LabelCount> byOrigin,
        List<DeletionAge> ages,
        Double medianAgeMinutes,
        Double omniMedianAgeMinutes) {}
