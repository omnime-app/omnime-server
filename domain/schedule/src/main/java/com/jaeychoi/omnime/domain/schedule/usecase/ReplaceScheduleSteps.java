package com.jaeychoi.omnime.domain.schedule.usecase;

import java.time.OffsetDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.exception.TooManyScheduleStepsException;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleSteps;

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
 */
@RequiredArgsConstructor
public class ReplaceScheduleSteps {

    /**
     * 한 일정이 담을 수 있는 단계 수. <b>쉰 개면 그것은 단계가 아니라 다른 일정이다</b> — 상한이 없으면
     * 실수 한 번으로 한 일정에 수천 행이 달린다.
     */
    static final int MAX_STEPS = 50;

    private final ScheduleRepository schedules;
    private final ScheduleSteps steps;

    public List<ScheduleStep> replace(UUID userId, UUID scheduleId, List<String> titles) {
        if (schedules.findByIdAndUserId(scheduleId, userId).isEmpty()) {
            throw new ScheduleNotFoundException(scheduleId);
        }
        if (titles.size() > MAX_STEPS) {
            throw new TooManyScheduleStepsException(MAX_STEPS);
        }

        Map<String, Deque<OffsetDateTime>> carried = doneAtByTitle(steps.of(scheduleId));
        List<ScheduleStep> replaced = new ArrayList<>(titles.size());
        for (int index = 0; index < titles.size(); index++) {
            String title = titles.get(index);
            replaced.add(new ScheduleStep(UUID.randomUUID(), title, index, takeDoneAt(carried, title)));
        }

        steps.replace(scheduleId, replaced);
        return replaced;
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
