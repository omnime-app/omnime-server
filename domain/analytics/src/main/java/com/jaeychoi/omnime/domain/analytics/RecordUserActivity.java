package com.jaeychoi.omnime.domain.analytics;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import lombok.RequiredArgsConstructor;

/**
 * 인증된 요청이 올 때마다 불리고, 사용자마다 <b>UTC 하루에 한 번만</b> 저장소에 쓴다.
 *
 * <p>모든 요청에 쓰기를 붙이지 않으려고 오늘 이미 적은 사용자를 인스턴스 메모리에 든다. 날짜가 바뀌면
 * 통째로 버리므로 크기는 그날 활성 사용자 수를 넘지 않는다. 인스턴스가 여럿이거나 재시작하면 같은 날
 * 같은 사용자를 다시 쓰게 되는데, 그 중복은 저장소의 기본키가 접는다 — 메모리는 쓰기 횟수를 줄이는
 * 장치이지 정확성을 지키는 장치가 아니다.
 */
@RequiredArgsConstructor
public class RecordUserActivity {

    private final UserActivityRepository activity;
    private final Clock clock;
    private volatile RecordedDay recordedDay = new RecordedDay(LocalDate.MIN, ConcurrentHashMap.newKeySet());

    public void record(UUID userId) {
        if (userId == null) {
            return;
        }
        LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
        RecordedDay current = recordedDay;
        if (!current.day().equals(today)) {
            // 자정에 두 요청이 동시에 새 날을 만들면 한쪽 기록이 버려져 한 번 더 쓰일 뿐이다.
            current = new RecordedDay(today, ConcurrentHashMap.newKeySet());
            recordedDay = current;
        }
        if (!current.users().add(userId)) {
            return;
        }
        if (!activity.recordDay(userId, today)) {
            current.users().remove(userId);
        }
    }

    private record RecordedDay(LocalDate day, Set<UUID> users) {}
}
