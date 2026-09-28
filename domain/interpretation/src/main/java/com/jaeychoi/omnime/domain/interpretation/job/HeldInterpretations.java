package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.AfterCommit;
import com.jaeychoi.omnime.support.common.CursorPage;
import com.jaeychoi.omnime.support.common.PageRequest;

import lombok.RequiredArgsConstructor;

/**
 * 한도를 다 써서 붙잡아 둔 요청을 다룬다.
 *
 * <p><b>스스로 풀리지 않는다.</b> 달이 바뀌어도 자동으로 돌지 않는다 — 저절로 돌면 새 달의 한도가
 * 앱을 열기도 전에 줄어 있고, 붙잡힌 그 회의는 이미 지났을 수도 있다. 무엇을 되살릴지는 사용자가
 * 고른다.
 *
 * <p><b>삭제는 한도와 무관하다.</b> 마음이 바뀐 것을 못 지우게 하면 보류함이 압력이 아니라 쓰레기가
 * 된다.
 */
@RequiredArgsConstructor
public class HeldInterpretations {

    private final InterpretationJobRepository jobs;
    private final InterpretationQuota quota;
    private final InterpretationJobQueue queue;
    private final AfterCommit afterCommit;
    private final Clock clock;

    /** 한 페이지에 담는 최대 개수. 앱이 더 큰 값을 보내도 여기서 잘린다. */
    public static final int MAX_PAGE_SIZE = 50;

    private static final int DEFAULT_PAGE_SIZE = 20;

    /**
     * 보관함 한 페이지. <b>총 개수는 첫 페이지에서만 센다</b> — 세는 데 목록과 별개의 조회가 한 번 더
     * 들고, 뒷 페이지에서 다시 세도 화면이 쓰는 숫자는 처음 것뿐이다.
     */
    public CursorPage<InterpretationJob> list(UUID userId, UUID afterId, Integer size) {
        // 0 이하는 틀린 요청이라 400이다(다른 목록과 같게). 상한을 넘는 것은 상한까지 준다.
        if (size != null && size < 1) {
            throw new PageRequest.InvalidPageRequestException("size must be at least 1: " + size);
        }
        int limit = Math.min(size == null ? DEFAULT_PAGE_SIZE : size, MAX_PAGE_SIZE);
        // 하나 더 읽어 다음 페이지가 있는지 본다. 개수를 또 세는 것보다 싸다.
        List<InterpretationJob> found = jobs.findHeldPage(userId, afterId, limit + 1);
        boolean hasNext = found.size() > limit;
        List<InterpretationJob> page = hasNext ? found.subList(0, limit) : found;
        String nextCursor =
                hasNext && !page.isEmpty() ? page.get(page.size() - 1).id().toString() : null;
        Optional<Long> total = afterId == null ? Optional.of(jobs.countHeld(userId)) : Optional.empty();
        return new CursorPage<>(page, nextCursor, hasNext, total);
    }

    /**
     * 붙잡아 둔 요청이 있고 <b>지금 풀 자리도 있는</b> 사용자들.
     *
     * <p>남은 한도를 함께 보는 것이 이 조회의 전부다. 보관함에 무언가 있다는 것만으로 알리면 한도를
     * 다 쓴 그 순간에 "이제 보낼 수 있어요"가 울린다 — 사용자가 방금 막힌 자리에서.
     *
     * <p><b>풀어 주지는 않는다.</b> 달이 바뀌어도 저절로 돌지 않는다는 이 클래스의 규칙은 그대로다.
     * 무엇을 되살릴지는 여전히 사용자가 고르고, 여기서 하는 일은 고를 수 있게 됐다고 알리는 것뿐이다.
     */
    public List<ResumableHeldRequests> resumable(int limit) {
        return jobs.findUserIdsWithHeldJobs(limit).stream()
                .filter(quota::hasRemaining)
                .map(userId ->
                        new ResumableHeldRequests(userId, quota.periodOf(userId).startsAt(), jobs.countHeld(userId)))
                .toList();
    }

    /**
     * 붙잡아 둔 요청 하나를 다시 흘려보낸다. <b>한도가 있어야 한다</b> — 없는 동안 풀어 봐야 곧바로
     * 다시 붙잡히고, 그 왕복은 사용자에게 아무것도 알려 주지 않는다.
     *
     * <p><b>한도는 보낸 날이 아니라 푸는 오늘 깎인다.</b> 8월에 붙잡힌 것을 9월에 풀면 9월 몫이 준다 —
     * 그러지 않으면 달이 바뀔 때마다 쌓아 둔 보류가 한 달치를 통째로 우회한다.
     *
     * <p>큐에 싣는 것은 커밋 뒤다. 롤백된 요청이 큐에 남으면 워커가 없는 잡을 집는다.
     *
     * <p><b>AI 대화로 보낸 요청은 줄을 선다</b>({@link InterpretationJob#conversational}). 이 사람의 앞의 대화 요청이 아직
     * 읽히는 중이면 푼 요청은 큐에 가지 않고 기다리는 묶음({@code WAITING})이 된다 — 한도는 지금 깎고, 앞의 것이 끝나면 차례대로
     * 올라간다({@link PromoteWaitingBundle}). 판정과 저장은 한도 잠금 하나 안에서 한다.
     */
    public InterpretationJob resume(UUID userId, UUID jobId) {
        return jobs.withQuotaLock(userId, () -> {
            InterpretationJob held = jobs.findByIdAndUserId(jobId, userId)
                    .filter(job -> job.status() == InterpretationJobStatus.HELD)
                    .orElseThrow(() -> new InterpretationJobNotFoundException(jobId));
            boolean waits = held.conversational()
                    && (jobs.hasConversationInFlight(userId)
                            || !jobs.findWaiting(userId).isEmpty());
            InterpretationJob resumed = held.resumed(clock.instant());
            // 검사와 저장이 갈라져 있으면 동시에 푼 여러 건이 남은 한 칸을 함께 통과한다. 자리가 있을
            // 때만 쓰는 한 번의 저장으로 합친다.
            InterpretationJob saved = quota.saveIfRemaining(userId, waits ? resumed.waiting() : resumed)
                    .orElseThrow(quota::exhausted);
            if (!waits) {
                afterCommit.run(() -> queue.enqueue(saved.id()));
            }
            return saved;
        });
    }

    /**
     * 붙잡아 둔 것만 지운다. 이미 돌기 시작한 잡을 여기서 지우면 워커가 없는 것을 집는다.
     *
     * <p>없는 것을 지워 달라고 해도 조용히 끝낸다. 화면에서 <b>밀어서 지우는 손짓</b>은 되돌리기가
     * 붙어 있어 같은 요청이 두 번 올 수 있고, 두 번째가 실패로 보이면 사용자는 지워지지 않았다고 읽는다.
     */
    public void discard(UUID userId, UUID jobId) {
        jobs.findByIdAndUserId(jobId, userId)
                .filter(job -> job.status() == InterpretationJobStatus.HELD)
                .ifPresent(job -> jobs.deleteById(job.id()));
    }

    /** 화면이 "10월 1일에 처리할 수 있어요"를 그릴 때 쓰는 값. */
    public Instant resetsAt(UUID userId) {
        return quota.resetsAt(userId);
    }
}
