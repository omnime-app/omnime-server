package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.ai.WrittenNote;
import com.jaeychoi.omnime.support.common.AfterCommit;

import lombok.RequiredArgsConstructor;

/**
 * 해석할 입력을 잡으로 남기고 대기열에 싣는다. 여기까지가 요청 안에서 하는 일의 전부다.
 *
 * <p><b>먼저 저장하고 그다음 싣는다.</b> 순서를 뒤집으면 워커가 아직 존재하지 않는 잡을 꺼낸다.
 * 반대로 저장 뒤 발행이 실패하면 {@code PENDING}으로 남고 복구 스윕이 다시 싣는다 — 그래서 이 순서만
 * 유실이 없다.
 */
@RequiredArgsConstructor
public class EnqueueInterpretation {

    private final InterpretationJobRepository jobs;
    private final InterpretationJobQueue queue;
    private final AfterCommit afterCommit;

    private final InterpretationQuota quota;

    private final Clock clock;

    /**
     * 사용자가 스스로 보낸 말 하나. 앱 안에서 쓴 것과 공유 시트로 보낸 것을 함께 받는다.
     *
     * <p><b>한도를 다 썼으면 거절하지 않고 붙잡아 둔다.</b> 사용자는 사진을 찍고 올리고 제출까지
     * 마친 뒤에 여기 닿는다 — 그것을 버리면 남는 감정은 "포기해야 하나"가 아니라 "날렸다"이고,
     * 다시 하려면 처음부터 해야 한다. 잡은 남고 큐에만 실리지 않는다.
     *
     * <p>돌려주는 잡의 상태로 호출부가 갈린다. {@code HELD}면 화면이 보류를 알리고, 그 외에는
     * 평소처럼 진행한다.
     *
     * <p>메모는 부르는 쪽이 메모장에서 <b>이미 가져온</b> 사본이다. 한도에 걸려 붙잡아 둬도 메모는 이 잡에 남는다 — 메모장으로
     * 돌려보내지 않는다. 보관함이 그 글을 들고 있고, 사용자는 거기서 풀거나 버린다.
     *
     * @param clientMessageId 앱이 이 말에 붙인 id. 없어도 된다. 같은 id의 말이 이미 있으면 저장이
     *     {@link DuplicateInterpretationMessageException}으로 끝난다 — 먼저 {@link #beginSubmission}으로 보고 오는 것이 정상 경로다
     * @param acceptsStepEdits 보낸 앱이 하위 작업을 고치는 제안을 그릴 줄 안다고 밝혔다
     * @param acceptsRenames 보낸 앱이 변경 제안의 새 칸(분 이동·새 제목·종류)을 그릴 줄 안다고 밝혔다
     */
    public InterpretationJob enqueueUserSubmitted(
            UUID userId,
            InterpretationEntryPoint entryPoint,
            UUID clientMessageId,
            String text,
            List<String> objectKeys,
            List<WrittenNote> memos,
            boolean acceptsStepEdits,
            boolean acceptsRenames) {
        InterpretationJob submitted = InterpretationJob.userSubmitted(
                userId,
                entryPoint,
                new InterpretationMessage(clientMessageId, text, objectKeys, memos, clock.instant()),
                acceptsStepEdits,
                acceptsRenames);
        // **자리가 있는지 보고 저장하는 것이 아니라, 자리가 있을 때만 저장한다.** 둘을 갈라 놓으면
        // 그 사이에 끼어든 요청 수만큼 상한을 넘고, 통과한 잡은 전부 모델을 부른다.
        Optional<InterpretationJob> charged = quota.saveIfRemaining(userId, submitted);
        if (charged.isEmpty()) {
            return jobs.save(submitted.held());
        }
        InterpretationJob job = charged.get();
        afterCommit.run(() -> queue.enqueue(job.id()));
        return job;
    }

    /**
     * 앱이 붙인 id로 이미 받은 말이 있으면 그 말이 든 요청. id가 없으면 빈 값이다.
     *
     * <p>응답을 못 받은 앱은 같은 말을 같은 id로 다시 보낸다. 그때 새 요청을 만들면 한도가 두 번 깎이고 모델도 두 번 불린다 —
     * 사용자는 한 번 보냈다.
     */
    public Optional<InterpretationJob> findSubmitted(UUID userId, UUID clientMessageId) {
        return clientMessageId == null ? Optional.empty() : jobs.findByClientMessageId(userId, clientMessageId);
    }

    /**
     * 보내기를 시작한다 — <b>부르는 쪽 트랜잭션 안에서</b> 이 사람의 한도 잠금을 잡고, 이미 받은 말이면 그 요청을 돌려준다.
     *
     * <p>잠금 뒤에 다시 보는 이유는 동시에 온 같은 말 둘이다. 둘 다 잠금 밖의 {@link #findSubmitted}를 빈손으로 지날 수 있다
     * — 잠금이 둘을 줄 세우므로 뒤에 온 쪽은 여기서 앞의 것이 남긴 요청을 본다. id가 없어도 잠금은 잡는다: 메모를 빼기 전에
     * 한도 잠금을 먼저 잡는 순서가 모든 보내기에서 같아야 서로를 기다리며 멈추지 않는다.
     */
    public Optional<InterpretationJob> beginSubmission(UUID userId, UUID clientMessageId) {
        jobs.lockQuota(userId);
        return findSubmitted(userId, clientMessageId);
    }

    /**
     * 이미 있는 일정의 메모를 하위 작업으로 나눠 달라는 요청.
     *
     * <p><b>보내기와 같은 자리를 지난다.</b> 잡 행이 생기므로 한도가 지금 방식 그대로 세어지고,
     * 다 썼으면 거절이 아니라 붙잡아 둔다 — 사용자가 버튼을 눌러 놓고 "다음 달에 다시"를 듣는 것과
     * 아무것도 못 받는 것은 다르다.
     *
     * <p>대상 일정이 이 사용자의 것인지는 <b>부르는 쪽이 이미 확인했다.</b> 여기서 다시 보면
     * {@code domain:interpretation}이 일정 도메인을 알아야 한다.
     */
    public InterpretationJob enqueueStepSuggestion(UUID userId, UUID scheduleId, String note) {
        InterpretationJob submitted = InterpretationJob.splitSteps(userId, scheduleId, note, clock.instant());
        Optional<InterpretationJob> charged = quota.saveIfRemaining(userId, submitted);
        if (charged.isEmpty()) {
            return jobs.save(submitted.held());
        }
        InterpretationJob job = charged.get();
        afterCommit.run(() -> queue.enqueue(job.id()));
        return job;
    }

    /**
     * 이미 있는 일정 하나를 분석해 달라는 요청. 하위 작업 나누기와 같은 자리를 지난다 — 한도를 세고, 다 썼으면 붙잡아 둔다.
     *
     * <p><b>같은 일정을 이미 분석하고 있으면</b>(대기·실행 중) 한도를 깎지 않고 {@link AnalysisInProgressException}이다.
     * 판정은 한도를 세는 잠금 안에서 한다({@link InterpretationJobRepository#saveIfWithinQuota}).
     *
     * <p>이 사람이 그 일정을 고칠 수 있는지와 메모를 몇 자까지 읽을지는 <b>부르는 쪽이 이미 정했다.</b>
     *
     * @param notes 요청할 때 읽은 메모. 비어 있어도 된다
     */
    public InterpretationJob enqueueAnalysis(UUID userId, UUID scheduleId, String notes) {
        InterpretationJob submitted = InterpretationJob.analysis(userId, scheduleId, notes, clock.instant());
        Optional<InterpretationJob> charged = quota.saveIfRemaining(userId, submitted);
        if (charged.isEmpty()) {
            return jobs.save(submitted.held());
        }
        InterpretationJob job = charged.get();
        afterCommit.run(() -> queue.enqueue(job.id()));
        return job;
    }

    /**
     * 연동한 메신저에서 받아 둔 메시지 하나. 이미 그 메시지로 만든 잡이 있으면 빈 값이다 — 제공자의
     * 재전송이 같은 메시지를 두 번 해석하게 두지 않는다.
     */
    public Optional<InterpretationJob> enqueueReceivedMessage(
            UUID userId, String providerKey, String text, UUID sourceMessageId) {
        // **월 상한을 보지 않는다.** 사용자가 누른 것이 아니라 단톡방에 메시지가 온 것이다 — 여기서
        // 한도를 깎으면 앱을 열지도 않은 사람이 "다 썼다"를 만난다. 이쪽 비용은 선별 관문과 한 달 AI 비용
        // 예산의 자동 분석 몫이 맡는다 — 몫을 다 쓰면 이번 달에는 더 읽지 않는다.
        Optional<InterpretationJob> job = quota.saveReceivedIfWithinBudget(
                userId,
                InterpretationJob.fromReceivedMessage(userId, providerKey, text, sourceMessageId, clock.instant()));
        job.ifPresent(saved -> afterCommit.run(() -> queue.enqueue(saved.id())));
        return job;
    }
}
