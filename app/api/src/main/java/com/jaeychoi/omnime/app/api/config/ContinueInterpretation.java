package com.jaeychoi.omnime.app.api.config;

import java.util.Optional;
import java.util.UUID;

import org.springframework.transaction.support.TransactionOperations;

import com.jaeychoi.omnime.domain.asset.AssetNotFoundException;
import com.jaeychoi.omnime.domain.interpretation.job.DeviceContext;
import com.jaeychoi.omnime.domain.interpretation.job.DuplicateInterpretationMessageException;
import com.jaeychoi.omnime.domain.interpretation.job.EnqueueInterpretation;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationContinuationException;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationContinuationException.Reason;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationImageResolver;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobNotFoundException;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobStatus;

import lombok.RequiredArgsConstructor;

/**
 * [남은 일정 찾기] — 앞 요청을 이어 찾는 요청을 받는다(사진 이어 찾기, 2026-11-02, 기획 omni-photo-continue). 앱은 글·사진 없이 이어 찾을 요청
 * id만 보낸다. <b>앱이 버튼을 껐다고 믿지 않고</b> 서버가 차례로 다시 본다 — 걸리면 요청을 만들지 않고 한도도 깎지 않는다.
 *
 * <ol>
 *   <li>같은 {@code clientMessageId}의 말을 이미 받았으면 그 요청을 그대로 돌려준다(보내기와 같은 규칙).
 *   <li>내 요청이 아니거나 없으면 404 — 남의 요청이 있는지 떠보지 못하게.
 *   <li>이어 찾을 기준이 없으면(끝나지 않았거나, 사진이 없었거나, 다 만들었으면) 409 {@code CONTINUATION_NOT_AVAILABLE}.
 *   <li>이미 이어 찾았으면 409 {@code ALREADY_CONTINUED}. 한도 잠금 안에서 한 번 더 보고, 마지막은 유일 색인이 지킨다.
 *   <li>앞 요청의 사진을 다시 볼 수 없으면(지워졌거나 올리기를 마치지 않았다) 409 {@code PHOTO_UNAVAILABLE}. AI를 부르지 않는다.
 *   <li>보통 요청과 같이 한도 한 칸을 깎고 남긴다 — 다 썼으면 붙잡힌다(부르는 쪽이 402를 낸다).
 * </ol>
 */
@RequiredArgsConstructor
public final class ContinueInterpretation {
    private final InterpretationJobRepository jobs;
    private final EnqueueInterpretation enqueueInterpretation;
    private final InterpretationImageResolver images;
    private final TransactionOperations transactions;

    /**
     * @param continueFrom 이어 찾을 요청
     * @throws InterpretationJobNotFoundException 내 요청이 아니거나 없다(404)
     * @throws InterpretationContinuationException 이어 찾을 수 없다(409, 까닭이 코드다)
     */
    public InterpretationJob submit(
            UUID userId,
            UUID clientMessageId,
            UUID continueFrom,
            Optional<DeviceContext> device,
            boolean acceptsStepEdits,
            boolean acceptsRenames) {
        Optional<InterpretationJob> received = enqueueInterpretation.findSubmitted(userId, clientMessageId);
        if (received.isPresent()) {
            return received.get();
        }
        InterpretationJob original = jobs.findByIdAndUserId(continueFrom, userId)
                .orElseThrow(() -> new InterpretationJobNotFoundException(continueFrom));
        if (original.continueAfter() == null
                || original.status() != InterpretationJobStatus.DONE
                || original.objectKeys().isEmpty()) {
            throw new InterpretationContinuationException(continueFrom, Reason.CONTINUATION_NOT_AVAILABLE);
        }
        if (jobs.hasContinuation(continueFrom)) {
            throw new InterpretationContinuationException(continueFrom, Reason.ALREADY_CONTINUED);
        }
        try {
            // 내 것이고 올리기를 마친 사진인지 — 실행할 때와 같은 검사다. 읽기 주소는 여기서 버린다(실행할 때 새로 받는다).
            images.resolve(userId, original.objectKeys());
        } catch (AssetNotFoundException gone) {
            throw new InterpretationContinuationException(continueFrom, Reason.PHOTO_UNAVAILABLE, gone);
        }
        try {
            return transactions.execute(status -> enqueueInterpretation
                    .beginSubmission(userId, clientMessageId)
                    .orElseGet(() -> enqueueInterpretation.enqueueContinuation(
                            original, clientMessageId, device, acceptsStepEdits, acceptsRenames)));
        } catch (DuplicateInterpretationMessageException duplicate) {
            // 잠금 안에서 보고 왔는데도 같은 말 id의 유일 색인이 막았다. 먼저 들어간 요청을 돌려준다.
            return enqueueInterpretation.findSubmitted(userId, clientMessageId).orElseThrow(() -> duplicate);
        }
    }
}
