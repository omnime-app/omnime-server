package com.jaeychoi.omnime.domain.schedule.sharing.manage;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleLimitException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;

import lombok.RequiredArgsConstructor;

/**
 * 공유 관리 목록과 한도 시트의 목록. 커서로 이어 읽는다(앱은 5개씩).
 *
 * <p>줄은 저장소가 고르고, 제목 같은 잠긴 칸은 일정을 소유자별로 한 번씩 읽어 푼다 — 한 페이지에 소유자는 많아야 페이지 크기만큼이다.
 */
@RequiredArgsConstructor
public class ListMySharing {

    public static final int MAX_LIMIT = 50;

    public enum Side {
        /** 내가 공유한 일정 */
        OWNED,
        /** 공유받은 일정 */
        RECEIVED
    }

    private final MySharing sharing;
    private final ScheduleRepository schedules;
    private final ScheduleMembers members;
    private final Clock clock;

    public MySharingPage list(UUID userId, Side side, String cursor, int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new InvalidScheduleLimitException(limit);
        }
        SharingCursor after = SharingCursor.decode(cursor);
        List<SharedEntry> rows = side == Side.OWNED
                ? sharing.owned(userId, clock.instant(), after, limit + 1)
                : sharing.received(userId, after, limit + 1);
        boolean hasNext = rows.size() > limit;
        List<SharedEntry> page = hasNext ? rows.subList(0, limit) : rows;
        Map<UUID, Schedule> found = schedulesOf(page);
        Map<UUID, String> owners = side == Side.RECEIVED
                ? members.nicknamesOf(page.stream().map(SharedEntry::ownerId).collect(Collectors.toSet()))
                : Map.of();
        List<MySharedSchedule> content = page.stream()
                .filter(row -> found.containsKey(row.scheduleId()))
                .map(row -> new MySharedSchedule(
                        found.get(row.scheduleId()),
                        row.myRole(),
                        owners.get(row.ownerId()),
                        row.memberCount(),
                        row.liveLinkCount()))
                .toList();
        String next = hasNext
                ? new SharingCursor(page.getLast().startAt(), page.getLast().scheduleId()).encode()
                : null;
        return new MySharingPage(content, next);
    }

    public SharingSummary summary(UUID userId) {
        return sharing.summaryOf(userId, clock.instant());
    }

    /** 내가 켜 둔 링크를 전부 끈다. 이미 들어온 사람은 그대로 남는다. 끈 수. */
    public int revokeAllLinks(UUID userId) {
        return sharing.revokeAllLinksOf(userId, clock.instant());
    }

    private Map<UUID, Schedule> schedulesOf(List<SharedEntry> page) {
        Map<UUID, Set<UUID>> byOwner = page.stream()
                .collect(Collectors.groupingBy(
                        SharedEntry::ownerId, Collectors.mapping(SharedEntry::scheduleId, Collectors.toSet())));
        return byOwner.entrySet().stream()
                .flatMap(entry -> schedules.findAllByIdInAndUserId(entry.getValue(), entry.getKey()).stream())
                .collect(Collectors.toMap(Schedule::id, Function.identity()));
    }
}
