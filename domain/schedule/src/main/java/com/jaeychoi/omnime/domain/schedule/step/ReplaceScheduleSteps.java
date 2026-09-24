package com.jaeychoi.omnime.domain.schedule.step;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.support.common.UuidV7;

import lombok.RequiredArgsConstructor;

/**
 * 단계 목록을 통째로 바꾼다.
 *
 * <p>순서는 <b>받은 차례가 곧 순서다.</b> 클라이언트가 보낸 {@code sortOrder}를 믿으면 빠진 번호와
 * 겹친 번호가 그대로 들어와 유니크 제약에 걸린다 — 화면이 보여준 차례가 사용자가 정한 것이다.
 *
 * <p><b>해낸 표시는 제목을 따라 물려받는다.</b> 통째로 바꾼다고 체크까지 비우면, 다섯 단계 중 둘을
 * 해 둔 사람이 여섯 번째 줄을 더하는 순간 그 둘이 사라진다 — 한 일을 지우는 것은 줄을 더한 대가로
 * 치르기에 너무 크다. 같은 제목이 여럿이면 앞에서부터 짝짓는다.
 *
 * <p>제목을 고친 줄은 체크가 풀린다. 글자가 달라진 줄은 <b>다른 일</b>로 보는 것이고, 그 판단은
 * 고친 사람이 방금 그 줄을 보고 있었다는 점에서 놀랍지 않다. 신원으로 이으려면 앱이 줄마다 id를
 * 보내야 해 주고받는 모양이 바뀐다 — 그때 다시 본다.
 *
 * <p><b>줄 id도 제목을 따라 물려받는다.</b> 반복 일정의 체크는 (줄 id, 회차) 키로 따로 살아서, 목록을 저장할 때마다 id가
 * 새로 나오면 모든 회차의 체크가 사라진다. 같은 제목끼리 앞에서부터 짝짓고, 짝이 없는 줄만 새 id를 받는다. 사라진 줄의
 * 체크는 저장소가 같은 트랜잭션에서 지운다.
 *
 * <p>한도는 <b>늘리는 쪽만</b> 막는다. 한도는 내려갈 수 있고(50 → 20, 구독이 끝나 무료로), 그때 이미
 * 더 많이 가진 일정을 자르면 사용자가 적어 둔 것이 사라진다. 그래서 개수는 "한도를 넘고 전보다 늘었을
 * 때", 제목 길이는 "원래 없던 제목일 때"만 본다 — 넘친 일정에서도 체크·줄이기·다른 줄 고치기는 된다.
 */
@RequiredArgsConstructor
public class ReplaceScheduleSteps {

    private final ScheduleRepository schedules;
    private final ScheduleSteps steps;
    private final ScheduleStepChecks checks;
    private final ScheduleStepLimit stepLimit;
    /** 하위 작업 제목의 글자 수. 일정 제목과 같다 — 요금제와 상관없다. */
    private final int maxTitleLength;

    private final Clock clock;

    public List<ScheduleStep> replace(UUID userId, UUID scheduleId, List<String> titles) {
        if (schedules.findByIdAndUserId(scheduleId, userId).isEmpty()) {
            throw new ScheduleNotFoundException(scheduleId);
        }
        List<ScheduleStep> existing = steps.of(scheduleId);
        checkLimits(userId, existing, titles);

        Map<String, Deque<OffsetDateTime>> carried = doneAtByTitle(existing);
        Map<String, Deque<UUID>> ids = idsByTitle(existing);
        List<ScheduleStep> replaced = new ArrayList<>(titles.size());
        for (int index = 0; index < titles.size(); index++) {
            String title = titles.get(index);
            replaced.add(new ScheduleStep(takeId(ids, title), title, index, takeDoneAt(carried, title)));
        }

        steps.replace(scheduleId, replaced);
        return replaced;
    }

    /**
     * 줄마다 해낸 여부까지 정해 바꾼다. 말로 "리허설 완료로"라고 한 것처럼 체크가 제목과 함께 오는 자리가
     * 쓴다. 해낸 줄은 이미 해낸 시각이 있으면 그것을 물려받고, 없으면 지금이 된다.
     */
    public List<ScheduleStep> replaceEntries(UUID userId, UUID scheduleId, List<Entry> entries) {
        return replaceEntries(userId, scheduleId, entries, null);
    }

    /**
     * {@link #replaceEntries(UUID, UUID, List)}와 같되, <b>반복 일정이면 해낸 여부를 그 회차({@code occurrenceDate}, 원래
     * 날짜)의 체크로 적는다</b> — 목록은 계열이 함께 쓰고 체크는 회차마다다. 반복이 아니면 날짜를 보지 않는다.
     */
    public List<ScheduleStep> replaceEntries(
            UUID userId, UUID scheduleId, List<Entry> entries, LocalDate occurrenceDate) {
        Schedule schedule = schedules
                .findByIdAndUserId(scheduleId, userId)
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
        boolean perOccurrence = schedule.recurrence() != ScheduleRecurrence.NONE && occurrenceDate != null;
        List<String> titles = entries.stream().map(Entry::title).toList();
        List<ScheduleStep> existing = steps.of(scheduleId);
        checkLimits(userId, existing, titles);

        Map<String, Deque<OffsetDateTime>> carried = perOccurrence
                ? doneAtByTitle(checkedOn(scheduleId, existing, occurrenceDate))
                : doneAtByTitle(existing);
        Map<String, Deque<UUID>> ids = idsByTitle(existing);
        OffsetDateTime now = OffsetDateTime.now(clock);
        List<ScheduleStep> replaced = new ArrayList<>(entries.size());
        List<OffsetDateTime> doneAts = new ArrayList<>(entries.size());
        for (int index = 0; index < entries.size(); index++) {
            Entry entry = entries.get(index);
            OffsetDateTime doneAt = null;
            if (entry.done()) {
                OffsetDateTime inherited = takeDoneAt(carried, entry.title());
                doneAt = inherited == null ? now : inherited;
            }
            doneAts.add(doneAt);
            // 반복 계열의 단계는 계열 칸(doneAt)을 쓰지 않는다 — 해낸 여부는 회차의 체크로 적는다.
            replaced.add(
                    new ScheduleStep(takeId(ids, entry.title()), entry.title(), index, perOccurrence ? null : doneAt));
        }
        steps.replace(scheduleId, replaced);
        if (perOccurrence) {
            for (int index = 0; index < replaced.size(); index++) {
                UUID stepId = replaced.get(index).id();
                if (doneAts.get(index) != null) {
                    checks.check(
                            scheduleId,
                            stepId,
                            occurrenceDate,
                            doneAts.get(index).toInstant());
                } else {
                    checks.uncheck(scheduleId, stepId, occurrenceDate);
                }
            }
            return replaced.stream()
                    .map(step ->
                            new ScheduleStep(step.id(), step.title(), step.sortOrder(), doneAts.get(step.sortOrder())))
                    .toList();
        }
        return replaced;
    }

    /** 그 회차의 체크를 단계의 해낸 시각으로 옮겨 그린 목록. 물려받을 해낸 시각을 제목으로 찾는 데 쓴다. */
    private List<ScheduleStep> checkedOn(UUID scheduleId, List<ScheduleStep> existing, LocalDate occurrenceDate) {
        Map<UUID, OffsetDateTime> checked = checks.on(scheduleId, occurrenceDate);
        return existing.stream()
                .map(step -> new ScheduleStep(step.id(), step.title(), step.sortOrder(), checked.get(step.id())))
                .toList();
    }

    /**
     * 한 줄이라도 더 넣을 자리가 있는지. 없으면 {@link TooManyScheduleStepsException}. "AI로 정리하기"처럼
     * 나눈 뒤에야 넣는 일은 <b>부르기 전에</b> 여기서 막는다 — 나눠 놓고 받아들이는 순간 막히면 해석 한도만
     * 쓴다.
     */
    public void requireRoom(UUID userId, UUID scheduleId) {
        int maxSteps = stepLimit.maxStepsFor(userId);
        if (steps.of(scheduleId).size() >= maxSteps) {
            throw new TooManyScheduleStepsException(maxSteps);
        }
    }

    /** 바꿀 줄 하나 — 제목과 해낸 여부. */
    public record Entry(String title, boolean done) {}

    /**
     * 개수는 한도를 넘고 <b>전보다 늘었을 때</b>, 제목 길이는 <b>원래 없던 제목일 때</b>만 거절한다.
     *
     * <p>빈 제목은 여기서 보지 않는다. {@link ScheduleStep}이 한도와 상관없이 늘 거절한다.
     */
    private void checkLimits(UUID userId, List<ScheduleStep> existing, List<String> titles) {
        if (titles.size() > existing.size()) {
            int maxSteps = stepLimit.maxStepsFor(userId);
            if (titles.size() > maxSteps) {
                throw new TooManyScheduleStepsException(maxSteps);
            }
        }
        Set<String> kept = new HashSet<>();
        existing.forEach(step -> kept.add(step.title()));
        for (String title : titles) {
            String trimmed = title == null ? "" : title.strip();
            if (trimmed.length() > maxTitleLength && !kept.contains(trimmed)) {
                throw new ScheduleStepTitleTooLongException(maxTitleLength);
            }
        }
    }

    /**
     * 지금 있는 단계의 해낸 시각을 제목별로 모은다. 제목은 {@link ScheduleStep}이 다듬어 둔 값이라
     * 앞뒤 공백 때문에 못 잇는 일은 없다.
     */
    private Map<String, Deque<OffsetDateTime>> doneAtByTitle(List<ScheduleStep> existing) {
        Map<String, Deque<OffsetDateTime>> byTitle = new HashMap<>();
        for (ScheduleStep step : existing) {
            if (step.isDone()) {
                byTitle.computeIfAbsent(step.title(), key -> new ArrayDeque<>()).add(step.doneAt());
            }
        }
        return byTitle;
    }

    /** 지금 있는 단계의 id를 제목별로, 순서대로. */
    private static Map<String, Deque<UUID>> idsByTitle(List<ScheduleStep> existing) {
        Map<String, Deque<UUID>> byTitle = new HashMap<>();
        for (ScheduleStep step : existing) {
            byTitle.computeIfAbsent(step.title(), key -> new ArrayDeque<>()).add(step.id());
        }
        return byTitle;
    }

    /** 같은 제목의 옛 줄 id를 앞에서부터 하나 물려받는다. 없으면 새 id다. */
    private static UUID takeId(Map<String, Deque<UUID>> ids, String title) {
        Deque<UUID> queue = ids.get(title == null ? "" : title.strip());
        return queue == null || queue.isEmpty() ? UuidV7.generate() : queue.poll();
    }

    /**
     * 한 번 물려준 표시는 다시 쓰지 않는다. 같은 제목 둘 중 하나만 체크돼 있었다면 하나만 살아난다.
     *
     * <p>들어온 제목은 아직 {@link ScheduleStep}을 지나지 않아 앞뒤 공백이 붙어 있을 수 있다.
     * 저장된 쪽은 이미 다듬어져 있으므로 여기서 같은 모양으로 맞춘 뒤 찾는다.
     */
    private OffsetDateTime takeDoneAt(Map<String, Deque<OffsetDateTime>> carried, String title) {
        Deque<OffsetDateTime> queue = carried.get(title == null ? "" : title.strip());
        return queue == null || queue.isEmpty() ? null : queue.poll();
    }
}
