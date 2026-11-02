package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Clock;
import java.util.ArrayList;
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

    /** AI 대화에서 기다리는 묶음에 말을 더 붙여도 한 요청의 글자 수 안인지 본다. */
    private final InterpretationTextLimit textLimit;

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
     * <p><b>AI 대화로 보낸 말은 한 사람씩 줄을 선다</b>({@link InterpretationJob#conversational}). 이 사람의 앞의 대화 요청이
     * 아직 읽히는 중이면(대기·실행 중이거나 기다리는 묶음이 있으면) 이 말은 곧바로 큐에 가지 않는다.
     *
     * <ul>
     *   <li>기다리는 묶음이 있고 이 말이 거기 들어가면(같은 문, 합친 글이 요금제 글자 수 안) <b>맨 뒤 묶음에 붙는다</b>. 한도는
     *       깎지 않고 돌려주는 것은 그 묶음이다({@code WAITING})
     *   <li>아니면 <b>새 묶음</b>이 된다. 묶음이 생길 때 한도를 깎는다 — 없으면 여느 때처럼 붙잡아 둔다({@code HELD})
     * </ul>
     *
     * <p>줄이 비어 있으면 여느 때처럼 곧바로 싣는다 — 일부러 기다리게 하지 않는다. 판정과 저장은 이 사람의 한도 잠금 안에서 한 번에
     * 한다({@link InterpretationJobRepository#withQuotaLock}). 올려 보내는 쪽({@link PromoteWaitingBundle})이 같은 잠금을 잡으므로
     * 이미 올라간 묶음에 말이 붙는 일이 없다.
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
        return enqueueUserSubmitted(
                userId,
                entryPoint,
                clientMessageId,
                text,
                objectKeys,
                memos,
                List.of(),
                acceptsStepEdits,
                acceptsRenames);
    }

    /**
     * 모임·일정을 골라 보낸 말 하나. 나머지는 {@link #enqueueUserSubmitted(UUID, InterpretationEntryPoint, UUID, String, List,
     * List, boolean, boolean)}와 같다.
     *
     * @param mentions 입력창에서 고른 모임·일정({@link MessageMention}). 고르지 않았으면 비어 있다
     * @throws InvalidMessageMentionException 이름표가 글과 맞지 않는다(400)
     */
    public InterpretationJob enqueueUserSubmitted(
            UUID userId,
            InterpretationEntryPoint entryPoint,
            UUID clientMessageId,
            String text,
            List<String> objectKeys,
            List<WrittenNote> memos,
            List<MessageMention> mentions,
            boolean acceptsStepEdits,
            boolean acceptsRenames) {
        return enqueueUserSubmitted(
                userId,
                entryPoint,
                clientMessageId,
                text,
                objectKeys,
                memos,
                mentions,
                Optional.empty(),
                acceptsStepEdits,
                acceptsRenames);
    }

    /**
     * 기기 문맥을 실은 말 하나. 나머지는 고른 것을 받는 쪽과 같다.
     *
     * @param device 앱이 이 말과 함께 실은 기기 문맥({@link DeviceContext}). 싣지 않았으면 비어 있다
     */
    public InterpretationJob enqueueUserSubmitted(
            UUID userId,
            InterpretationEntryPoint entryPoint,
            UUID clientMessageId,
            String text,
            List<String> objectKeys,
            List<WrittenNote> memos,
            List<MessageMention> mentions,
            Optional<DeviceContext> device,
            boolean acceptsStepEdits,
            boolean acceptsRenames) {
        InterpretationMessage message = new InterpretationMessage(
                clientMessageId, text, objectKeys, memos, clock.instant(), null, mentions, device);
        InterpretationJob submitted =
                InterpretationJob.userSubmitted(userId, entryPoint, message, acceptsStepEdits, acceptsRenames);
        if (!submitted.conversational()) {
            return startNow(userId, submitted);
        }
        return jobs.withQuotaLock(userId, () -> {
            List<InterpretationJob> waiting = jobs.findWaiting(userId);
            if (waiting.isEmpty() && !jobs.hasConversationInFlight(userId)) {
                return startNow(userId, submitted);
            }
            if (!waiting.isEmpty()) {
                InterpretationJob newest = waiting.getLast();
                if (fitsInto(newest, entryPoint, message)) {
                    return jobs.save(newest.gathering(message));
                }
            }
            return quota.saveIfRemaining(userId, submitted.waiting()).orElseGet(() -> jobs.save(submitted.held()));
        });
    }

    /** 곧바로 싣는 요청. 한도가 없으면 붙잡아 둔다. */
    /**
     * 앞 요청을 <b>이어 찾는</b> 요청을 남긴다(사진 이어 찾기, 2026-11-02). 보통 요청과 같이 한도 한 칸이고, 다 썼으면 붙잡힌다(402).
     *
     * <p><b>한 요청은 한 번만 이어 찾는다.</b> 이어 찾은 요청이 있는지는 한도 잠금 안에서 본다 — 같은 사람의 보내기는 이 잠금이 줄 세우므로 두 번
     * 누름·두 기기가 함께 지나가지 않는다. 마지막은 유일 색인이 지킨다. 걸리면 409 {@code ALREADY_CONTINUED}이고 아무것도 남지 않는다.
     *
     * <p>AI가 앞의 말을 읽는 중이면 줄을 서되 <b>제 묶음</b>이다 — 기다리는 묶음에 붙지 않는다. 붙으면 이어 찾기가 다른 말의 글과 섞인다.
     *
     * @param original 이어 찾을 요청. 이 사람의 것이고 기준이 있으며 사진을 볼 수 있는지는 부르는 쪽이 이미 봤다
     */
    public InterpretationJob enqueueContinuation(
            InterpretationJob original,
            UUID clientMessageId,
            Optional<DeviceContext> device,
            boolean acceptsStepEdits,
            boolean acceptsRenames) {
        UUID userId = original.userId();
        InterpretationJob submitted = InterpretationJob.continuing(
                original, clientMessageId, device, clock.instant(), acceptsStepEdits, acceptsRenames);
        return jobs.withQuotaLock(userId, () -> {
            if (jobs.hasContinuation(original.id())) {
                throw new InterpretationContinuationException(
                        original.id(), InterpretationContinuationException.Reason.ALREADY_CONTINUED);
            }
            if (jobs.findWaiting(userId).isEmpty() && !jobs.hasConversationInFlight(userId)) {
                return startNow(userId, submitted);
            }
            return quota.saveIfRemaining(userId, submitted.waiting()).orElseGet(() -> jobs.save(submitted.held()));
        });
    }

    private InterpretationJob startNow(UUID userId, InterpretationJob submitted) {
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
     * 이 말이 그 묶음에 들어가는지 — 같은 문으로 들어왔고, 붙여도 한 요청의 글자 수 안이다. 넘으면 새 묶음을 연다. 한 번에
     * 보낼 수 있는 글을 묶음이 넘기면 모델이 한 번에 읽는 글이 요금제가 허락한 것보다 길어진다.
     *
     * <p><b>모임·일정을 고른 말은 묶이지 않는다</b> — 고른 말이 앞 묶음에 붙지도, 고른 말의 묶음에 다른 말이 붙지도 않는다. 고른
     * 것은 그 말 하나의 뜻이다("@러닝 크루 토요일 7시"). 묶음은 한 번에 읽히므로, 묶이면 고르지 않은 덧붙임까지 그 모임 일정이
     * 되거나 다른 말에서 고른 것이 한 묶음에 섞인다.
     */
    private boolean fitsInto(
            InterpretationJob bundle, InterpretationEntryPoint entryPoint, InterpretationMessage message) {
        if (!bundle.gathers(entryPoint)
                || message.hasMentions()
                || bundle.messages().stream().anyMatch(InterpretationMessage::hasMentions)) {
            return false;
        }
        List<InterpretationMessage> gathered = new ArrayList<>(bundle.messages());
        gathered.add(message);
        return textLimit.admits(bundle.userId(), entryPoint, gathered);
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
     * 이미 있는 일정 하나를 분석해 달라는 요청. 보내기와 같은 자리를 지난다 — 한도를 세고, 다 썼으면 붙잡아 둔다.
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
     * 연동한 메신저 방에 올라온 글 — 방 묶음 하나 또는 밴드 글 하나. 이미 그 글·그 묶음으로 만든 잡이 있으면 빈 값이다 — 제공자의
     * 재전송도, 나눠 주다 죽은 묶음을 다시 나눠 주는 것도 같은 글을 두 번 해석하게 두지 않는다.
     *
     * <p><b>부르는 쪽 트랜잭션 안에서 부를 수 있다.</b> 방 묶음을 나눠 주는 쪽은 받아 둔 메시지를 쓰는 것과 이 잡을 한 트랜잭션에
     * 넣는다 — 그래야 둘 중 하나만 남는 일이 없다. 싣기는 그 트랜잭션이 끝난 뒤다.
     *
     * @param posts 방에 올라온 차례의 글. 말마다 받아 둔 메시지와 올라온 시각을 든다
     */
    public Optional<InterpretationJob> enqueueRoomPosts(
            UUID userId, String providerKey, RoomOrigin origin, List<InterpretationMessage> posts) {
        // **월 상한을 보지 않는다.** 사용자가 누른 것이 아니라 단톡방에 메시지가 온 것이다 — 여기서
        // 한도를 깎으면 앱을 열지도 않은 사람이 "다 썼다"를 만난다. 이쪽 비용은 선별 관문과 한 달 AI 비용
        // 예산의 자동 분석 몫이 맡는다 — 몫을 다 쓰면 이번 달에는 더 읽지 않는다.
        Optional<InterpretationJob> job = quota.saveReceivedIfWithinBudget(
                userId, InterpretationJob.fromRoom(userId, providerKey, origin, posts, clock.instant()));
        job.ifPresent(saved -> afterCommit.run(() -> queue.enqueue(saved.id())));
        return job;
    }
}
