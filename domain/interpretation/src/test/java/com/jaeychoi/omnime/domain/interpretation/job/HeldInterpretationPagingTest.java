package com.jaeychoi.omnime.domain.interpretation.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.support.common.CursorPage;
import com.jaeychoi.omnime.support.common.PageRequest.InvalidPageRequestException;
import com.jaeychoi.omnime.support.common.QuotaPeriod;

/**
 * 보관함을 통째로 내려보내지 않는다.
 *
 * <p><b>보류는 스스로 줄지 않는다.</b> 한도를 넘긴 뒤로 보내는 족족 쌓이기만 해서 한 달에 수백 건이
 * 될 수 있다 — 다른 목록과 달리 "많아야 이 정도"라고 말할 근거가 없다.
 */
class HeldInterpretationPagingTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = seoul(2026, 9, 2);

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final RecordingInterpretationJobQueue queue = new RecordingInterpretationJobQueue();

    /** 새것부터 나온다. 방금 막힌 것이 목록 맨 아래 있으면 사용자는 자기 요청을 찾지 못한다. */
    @Test
    void handsBackTheNewestFirst() {
        List<InterpretationJob> held = hold(5);

        List<InterpretationJob> page = heldRequests().list(USER_ID, null, null).content();

        assertThat(page.stream().map(InterpretationJob::id))
                .containsExactly(
                        held.get(4).id(),
                        held.get(3).id(),
                        held.get(2).id(),
                        held.get(1).id(),
                        held.get(0).id());
    }

    /** 커서를 따라가면 같은 것을 두 번 보지도, 사이에서 하나를 잃지도 않는다. */
    @Test
    void walksEveryHeldRequestExactlyOnceAcrossPages() {
        List<InterpretationJob> held = hold(7);
        HeldInterpretations heldRequests = heldRequests();

        List<UUID> walked = new ArrayList<>();
        String cursor = null;
        do {
            CursorPage<InterpretationJob> page =
                    heldRequests.list(USER_ID, cursor == null ? null : UUID.fromString(cursor), 3);
            page.content().forEach(job -> walked.add(job.id()));
            cursor = page.nextCursor();
        } while (cursor != null);

        assertThat(walked)
                .as("일곱 건을 한 번씩만 지난다")
                .containsExactlyElementsOf(
                        held.reversed().stream().map(InterpretationJob::id).toList());
    }

    /** 마지막 페이지는 커서를 주지 않는다. 주면 앱이 빈 페이지를 한 번 더 부른다. */
    @Test
    void stopsHandingOutACursorOnTheLastPage() {
        hold(4);

        CursorPage<InterpretationJob> page = heldRequests().list(USER_ID, null, 4);

        assertThat(page.hasNext()).isFalse();
        assertThat(page.nextCursor()).isNull();
    }

    /**
     * <b>총 개수는 첫 페이지에만 있다.</b> 화면 머리의 "3건"과 아크 위의 배지가 그 숫자다 — 불러온
     * 만큼을 쓰면 스크롤할 때마다 숫자가 늘어난다. 뒷 페이지에서 다시 세는 것은 낭비다.
     */
    @Test
    void countsTheWholeBoxOnlyOnTheFirstPage() {
        List<InterpretationJob> held = hold(7);
        HeldInterpretations heldRequests = heldRequests();

        assertThat(heldRequests.list(USER_ID, null, 3).totalElements())
                .as("첫 페이지는 세 건만 실어도 일곱이라고 말한다")
                .contains(7L);
        assertThat(heldRequests.list(USER_ID, held.get(4).id(), 3).totalElements())
                .as("뒷 페이지는 세지 않는다")
                .isEmpty();
    }

    /** 앱이 무엇을 보내든 한 페이지는 상한을 넘지 않는다. 상한을 클라이언트에 맡기면 상한이 아니다. */
    @Test
    void refusesToHandBackMoreThanOnePageNoMatterWhatIsAsked() {
        hold(HeldInterpretations.MAX_PAGE_SIZE + 10);

        assertThat(heldRequests().list(USER_ID, null, 1_000).content()).hasSize(HeldInterpretations.MAX_PAGE_SIZE);
    }

    /**
     * 0이나 음수는 틀린 요청이라 400이다(다른 목록과 같게). 빈 페이지를 주면 "보류가 없다"와 구분되지 않는다 —
     * 예전에는 1로 고쳐 줬지만 목록마다 답이 달랐다(2026-09-23 경계값 시험).
     */
    @Test
    void refusesAnImpossiblePageSize() {
        hold(3);

        assertThatThrownBy(() -> heldRequests().list(USER_ID, null, 0)).isInstanceOf(InvalidPageRequestException.class);
        assertThatThrownBy(() -> heldRequests().list(USER_ID, null, -5))
                .isInstanceOf(InvalidPageRequestException.class);
    }

    /** 남의 보류는 내 페이지에도 내 총합에도 들어오지 않는다. */
    @Test
    void keepsOneUserBoxOutOfAnother() {
        hold(3);
        UUID stranger = UUID.randomUUID();
        enqueue()
                .enqueueUserSubmitted(
                        stranger, InterpretationEntryPoint.DIRECT, null, "남의 것", List.of(), List.of(), false, false);

        CursorPage<InterpretationJob> mine = heldRequests().list(USER_ID, null, null);

        assertThat(mine.content()).hasSize(3);
        assertThat(mine.totalElements()).contains(3L);
    }

    private List<InterpretationJob> hold(int count) {
        EnqueueInterpretation enqueue = enqueue();
        List<InterpretationJob> held = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            held.add(enqueue.enqueueUserSubmitted(
                    USER_ID, InterpretationEntryPoint.DIRECT, null, "보류 " + index, List.of(), List.of(), false, false));
        }
        assertThat(held).allMatch(job -> job.status() == InterpretationJobStatus.HELD);
        return held;
    }

    /** 상한이 0이라 보내는 족족 붙잡힌다. 쌓아 두는 상황을 만드는 가장 짧은 길이다. */
    private EnqueueInterpretation enqueue() {
        return new EnqueueInterpretation(
                jobs,
                queue,
                Runnable::run,
                quota(),
                new InterpretationTextLimit(anyone -> 100_000),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private HeldInterpretations heldRequests() {
        return new HeldInterpretations(jobs, quota(), queue, Runnable::run, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private InterpretationQuota quota() {
        return new InterpretationQuota(jobs, userId -> new QuotaPeriod(seoul(2026, 9, 1), seoul(2026, 10, 1)), 0);
    }

    private static Instant seoul(int year, int month, int day) {
        return LocalDate.of(year, month, day).atStartOfDay(SEOUL).toInstant();
    }
}
