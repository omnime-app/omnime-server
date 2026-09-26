package com.jaeychoi.omnime.domain.integration.calendar.disconnect;

import java.util.List;
import java.util.UUID;

/**
 * 동기화를 끈 결과.
 *
 * @param deleted 지운 일정 수(가져온 사본)
 * @param deletedShared 그중 함께하는 사람이 있던 것. 그 사람들의 달력에서도 사라졌다
 * @param unpaired 짝만 푼 일정 수(우리 원본)
 * @param generation 올린 뒤의 끄기 세대. 끈 기기가 이것을 기억해야 다음에 켤 때 스스로를 멈추지 않는다
 * @param pairedScheduleIds 끄기 전에 그 제공자와 짝지어져 있던 일정 id 전부(지운 것과 짝만 푼 것). 끈 기기가 외부 캘린더에
 *     남은 표식이 이 계정의 것인지 가르는 데 쓴다 — 짝이 풀린 뒤라 서버에 다시 물을 수 없다
 */
public record CalendarSyncDisconnection(
        int deleted, int deletedShared, int unpaired, long generation, List<UUID> pairedScheduleIds) {

    public CalendarSyncDisconnection {
        pairedScheduleIds = List.copyOf(pairedScheduleIds);
    }
}
