package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationInputKind;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationInputRequiredException;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationSource;
import com.jaeychoi.omnime.domain.interpretation.ai.WrittenNote;
import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 아직 해석되지 않은 입력 한 건. 수신과 해석 사이에 이 줄이 생기면서 둘이 같은 요청 안에 묶여 있지
 * 않아도 된다 — Slack의 3초 제한 안에서 끝나야 하는 것은 저장과 이 잡 하나를 남기는 것까지다.
 *
 * <p><b>이미지는 주소가 아니라 객체 키로 들고 있다.</b> 읽기 주소는 만료되는 presigned GET이라
 * (기본 1시간) 잡에 넣어 두면 재시도가 늦어졌을 때 이미 죽은 주소로 해석을 시도한다. 주소는 실행
 * 시점에 {@link InterpretationImageResolver}가 발급한다.
 *
 * <p><b>모달리티를 따로 들고 있지 않다.</b> 텍스트인지 이미지인지는 객체 키 배열이 비었는지 하나로
 * 정해지고, 그 판정은 {@link #direct}에만 있다. 컬럼을 하나 더 두면 두 값이 어긋날 수 있고, 어긋나면
 * 어느 쪽이 맞는지 알 방법이 없다.
 */
public record InterpretationJob(
        UUID id,
        UUID userId,
        String inputSource,
        String inputText,
        List<String> inputObjectKeys,
        UUID sourceMessageId,
        UUID retriedFromJobId,
        /** 원본에서 몇 번째 재시도인지. 원본은 0이다. 사슬이 끝없이 이어지는 것을 막는 데만 쓴다. */
        int retryDepth,
        InterpretationJobStatus status,
        int attempts,
        String lastError,
        /** 빈손으로 끝난 이유. 사용자에게 무엇을 고쳐 말하라고 안내할 근거다. 성공한 잡에는 없다. */
        InterpretationFailureReason failureReason,
        UUID interpretationId,
        Instant createdAt,
        /**
         * 무료 한도를 깎은 시각. <b>비어 있으면 아직 아무것도 깎지 않았다</b> — 연동에서 흘러들어온
         * 것이거나, 한도를 다 써서 붙잡아 둔 것이다.
         *
         * <p>만든 시각과 따로 두는 이유는 둘이 갈라지기 때문이다. 붙잡힌 요청은 사용자가 보관함에서
         * 푸는 날 비로소 <b>그날의</b> 한도를 깎는다. 만든 시각으로 세면 다음 달에 푼 요청이 지난달
         * 자리에 앉아 이번 달 한도를 하나도 깎지 않는다.
         */
        Instant chargedAt,
        /**
         * 워커를 기다리기 시작한 때. <b>시간 예산은 이 값에서 잰다</b> — 사용자가 겪는 것은 잡이
         * 언제 만들어졌는지가 아니라 자기가 얼마나 기다렸는지다.
         *
         * <p>붙잡아 둔 요청은 비어 있다. 아무도 기다리고 있지 않기 때문이고, 보관함에서 푸는 순간
         * 다시 채워진다. 이것을 만든 때로 재면 8월에 붙잡힌 것이 9월에 큐로 들어가자마자 예산을
         * 넘긴 것으로 보여 그대로 실패한다.
         */
        Instant queuedAt,
        Instant startedAt,
        Instant finishedAt,
        /**
         * 이 잡이 <b>무엇을 하는 잡인지</b>. 지금까지 쌓인 행은 전부 해석이라 비어 있고, 읽을 때
         * {@link InterpretationPurpose#INTERPRET}이 된다.
         */
        InterpretationPurpose purpose,
        /**
         * 하위 작업을 나눌·분석할 대상 일정. {@link InterpretationPurpose#SPLIT_STEPS}와 {@link InterpretationPurpose#ANALYZE}에만
         * 있다.
         *
         * <p>해석에는 없다 — 그쪽은 대상을 <b>모델이 읽어낸 말</b>로 찾고, 그 찾기가
         * {@code ScheduleTargetFinder}의 일이다. 여기서는 사용자가 그 일정을 열어 놓고 눌렀으므로
         * 찾을 것이 없다.
         */
        UUID targetScheduleId,
        /**
         * 보낸 앱이 하위 작업을 고치는 제안을 그릴 줄 아는가. 앱이 직접 보낸 입력에서만 참이 될 수 있다 —
         * 옛 앱은 모르는 제안을 빈 새 일정으로 읽고 목록에서 조용히 빼서, 그런 제안은 영원히 대기로 남는다.
         */
        boolean acceptsStepEdits,
        /**
         * 보낸 앱이 변경 제안의 새 칸(분 이동·새 제목·종류, 3-3)을 그릴 줄 아는가. 옛 앱은 이 칸들을 몰라 "바뀌는 것 없음"
         * 카드를 그리므로, 거짓이면 해석이 그 칸을 뺀다. 앱이 직접 보낸 입력에서만 참이 될 수 있다. 이름은 제목·종류만
         * 가리던 때의 것이다.
         */
        boolean acceptsRenames,
        /**
         * 함께 보낸 메모. 적은 차례(오래된 것이 먼저)다. {@code inputText}는 직접 적은 글만이고 비어 있을 수 있다.
         *
         * <p><b>메모장에서 가져온 사본이다.</b> 보내는 순간 메모장에서 빠지고 글은 이 잡에만 남는다 — 한도에 걸려 붙잡아 둔
         * 요청도 같다(메모장과 보관함의 역할 분리). 재시도와 보관함에서 풀기도 그대로 들고 간다.
         */
        List<WrittenNote> inputMemos) {

    public InterpretationJob {
        inputObjectKeys = inputObjectKeys == null ? List.of() : List.copyOf(inputObjectKeys);
        purpose = purpose == null ? InterpretationPurpose.INTERPRET : purpose;
        inputMemos = WrittenNote.inWrittenOrder(inputMemos);
    }

    /** 메모 칸이 생기기 전의 모양. 메모 없이 보낸 잡이다. */
    public InterpretationJob(
            UUID id,
            UUID userId,
            String inputSource,
            String inputText,
            List<String> inputObjectKeys,
            UUID sourceMessageId,
            UUID retriedFromJobId,
            int retryDepth,
            InterpretationJobStatus status,
            int attempts,
            String lastError,
            InterpretationFailureReason failureReason,
            UUID interpretationId,
            Instant createdAt,
            Instant chargedAt,
            Instant queuedAt,
            Instant startedAt,
            Instant finishedAt,
            InterpretationPurpose purpose,
            UUID targetScheduleId,
            boolean acceptsStepEdits,
            boolean acceptsRenames) {
        this(
                id,
                userId,
                inputSource,
                inputText,
                inputObjectKeys,
                sourceMessageId,
                retriedFromJobId,
                retryDepth,
                status,
                attempts,
                lastError,
                failureReason,
                interpretationId,
                createdAt,
                chargedAt,
                queuedAt,
                startedAt,
                finishedAt,
                purpose,
                targetScheduleId,
                acceptsStepEdits,
                acceptsRenames,
                List.of());
    }

    /** 제목·종류 바꾸기 칸이 생기기 전의 모양. 그 제안을 받지 않는 잡이다. */
    public InterpretationJob(
            UUID id,
            UUID userId,
            String inputSource,
            String inputText,
            List<String> inputObjectKeys,
            UUID sourceMessageId,
            UUID retriedFromJobId,
            int retryDepth,
            InterpretationJobStatus status,
            int attempts,
            String lastError,
            InterpretationFailureReason failureReason,
            UUID interpretationId,
            Instant createdAt,
            Instant chargedAt,
            Instant queuedAt,
            Instant startedAt,
            Instant finishedAt,
            InterpretationPurpose purpose,
            UUID targetScheduleId,
            boolean acceptsStepEdits) {
        this(
                id,
                userId,
                inputSource,
                inputText,
                inputObjectKeys,
                sourceMessageId,
                retriedFromJobId,
                retryDepth,
                status,
                attempts,
                lastError,
                failureReason,
                interpretationId,
                createdAt,
                chargedAt,
                queuedAt,
                startedAt,
                finishedAt,
                purpose,
                targetScheduleId,
                acceptsStepEdits,
                false);
    }

    /** 하위 작업 칸이 생기기 전의 모양. 그 제안을 받지 않는 잡이다. */
    public InterpretationJob(
            UUID id,
            UUID userId,
            String inputSource,
            String inputText,
            List<String> inputObjectKeys,
            UUID sourceMessageId,
            UUID retriedFromJobId,
            int retryDepth,
            InterpretationJobStatus status,
            int attempts,
            String lastError,
            InterpretationFailureReason failureReason,
            UUID interpretationId,
            Instant createdAt,
            Instant chargedAt,
            Instant queuedAt,
            Instant startedAt,
            Instant finishedAt,
            InterpretationPurpose purpose,
            UUID targetScheduleId) {
        this(
                id,
                userId,
                inputSource,
                inputText,
                inputObjectKeys,
                sourceMessageId,
                retriedFromJobId,
                retryDepth,
                status,
                attempts,
                lastError,
                failureReason,
                interpretationId,
                createdAt,
                chargedAt,
                queuedAt,
                startedAt,
                finishedAt,
                purpose,
                targetScheduleId,
                false);
    }

    /**
     * 이미 있는 일정의 메모를 하위 작업으로 나눠 달라는 요청.
     *
     * <p><b>동기 호출이 아니라 잡인 이유</b>는 한도 때문이다. 한도는 {@code interpretation_jobs}의
     * 행 수로 세는데, 동기로 부르면 그 행이 생기지 않아 셀 방법이 없다. 잡으로 두면 지금 있는
     * 절차가 그대로 먹고 — 초과가 0인 자리에서 판정된다 — 재시도·시간 예산·완료 알림도 따라온다.
     *
     * <p>출처는 <b>직접 입력</b>이다. 메신저에서 흘러든 것이 아니라 사용자가 버튼을 눌러 부른 것이다.
     */
    public static InterpretationJob splitSteps(UUID userId, UUID scheduleId, String text, Instant now) {
        if (text == null || text.isBlank()) {
            throw new InterpretationInputRequiredException();
        }
        return pending(
                        userId,
                        InterpretationSource.userSubmitted(
                                InterpretationEntryPoint.DIRECT, InterpretationInputKind.TEXT),
                        text,
                        List.of(),
                        null,
                        null,
                        0,
                        now,
                        now)
                .withPurpose(InterpretationPurpose.SPLIT_STEPS, scheduleId);
    }

    /**
     * 이미 있는 일정 하나를 <b>분석해 달라</b>는 요청. 글은 요청할 때 읽은 메모이고(요금제 글자 수에서 자른 것) <b>비어 있어도
     * 된다</b> — 제목·시각·종류만으로도 하위 작업을 나누거나 제목을 고칠 수 있다. 제목·시각 같은 나머지는 워커가 돌 때 일정에서
     * 다시 읽는다.
     *
     * <p>출처는 직접 입력이다. 분석 제안은 새 앱만 그리므로 하위 작업 고치기·새 칸을 받는다고 적어 둔다.
     */
    public static InterpretationJob analysis(UUID userId, UUID scheduleId, String notes, Instant now) {
        return pending(
                        userId,
                        InterpretationSource.userSubmitted(
                                InterpretationEntryPoint.DIRECT, InterpretationInputKind.TEXT),
                        notes == null || notes.isBlank() ? null : notes,
                        List.of(),
                        null,
                        null,
                        0,
                        now,
                        now)
                .withPurpose(InterpretationPurpose.ANALYZE, scheduleId)
                .accepting(true, true);
    }

    private InterpretationJob withPurpose(InterpretationPurpose newPurpose, UUID scheduleId) {
        return new InterpretationJob(
                id,
                userId,
                inputSource,
                inputText,
                inputObjectKeys,
                sourceMessageId,
                retriedFromJobId,
                retryDepth,
                status,
                attempts,
                lastError,
                failureReason,
                interpretationId,
                createdAt,
                chargedAt,
                queuedAt,
                startedAt,
                finishedAt,
                newPurpose,
                scheduleId,
                acceptsStepEdits,
                acceptsRenames,
                inputMemos);
    }

    /**
     * 사용자가 스스로 보낸 입력. 앱 안에서 쓴 것과 공유 시트로 보낸 것이 여기로 함께 들어오고,
     * {@code entryPoint}가 그 둘을 가른다.
     */
    public static InterpretationJob userSubmitted(
            UUID userId, InterpretationEntryPoint entryPoint, String text, List<String> objectKeys, Instant now) {
        return userSubmitted(userId, entryPoint, text, objectKeys, now, false);
    }

    /** {@code acceptsStepEdits}: 보낸 앱이 하위 작업을 고치는 제안을 그릴 줄 안다고 밝혔다. */
    public static InterpretationJob userSubmitted(
            UUID userId,
            InterpretationEntryPoint entryPoint,
            String text,
            List<String> objectKeys,
            Instant now,
            boolean acceptsStepEdits) {
        return userSubmitted(userId, entryPoint, text, objectKeys, now, acceptsStepEdits, false);
    }

    /** {@code acceptsRenames}: 보낸 앱이 변경 제안의 새 칸(분 이동·새 제목·종류)을 그릴 줄 안다고 밝혔다. 이름은 제목·종류만 가리던 때의 것이다. */
    public static InterpretationJob userSubmitted(
            UUID userId,
            InterpretationEntryPoint entryPoint,
            String text,
            List<String> objectKeys,
            Instant now,
            boolean acceptsStepEdits,
            boolean acceptsRenames) {
        return userSubmitted(userId, entryPoint, text, objectKeys, List.of(), now, acceptsStepEdits, acceptsRenames);
    }

    /**
     * 메모를 함께 보낸 입력. 글·사진·메모 중 <b>하나는</b> 있어야 한다 — 메모만 골라 보내는 흐름이 있다.
     *
     * <p>메모는 메모장에서 이미 빠진 사본이다. 가져오는 일은 부르는 쪽이 한다 — 이 모듈은 메모장을 모른다.
     */
    public static InterpretationJob userSubmitted(
            UUID userId,
            InterpretationEntryPoint entryPoint,
            String text,
            List<String> objectKeys,
            List<WrittenNote> memos,
            Instant now,
            boolean acceptsStepEdits,
            boolean acceptsRenames) {
        List<String> keys = objectKeys == null ? List.of() : List.copyOf(objectKeys);
        requireInput(text, keys, memos);
        InterpretationInputKind inputKind =
                keys.isEmpty() ? InterpretationInputKind.TEXT : InterpretationInputKind.IMAGE;
        return pending(
                        userId,
                        InterpretationSource.userSubmitted(entryPoint, inputKind),
                        text,
                        keys,
                        null,
                        null,
                        0,
                        now,
                        now)
                .accepting(acceptsStepEdits, acceptsRenames)
                .carrying(memos);
    }

    /** 글·사진·메모가 모두 비었으면 읽을 것이 없다. */
    private static void requireInput(String text, List<String> objectKeys, List<WrittenNote> memos) {
        if ((text == null || text.isBlank()) && objectKeys.isEmpty() && (memos == null || memos.isEmpty())) {
            throw new InterpretationInputRequiredException();
        }
    }

    /** 함께 보낸 메모를 싣는다. */
    private InterpretationJob carrying(List<WrittenNote> memos) {
        return new InterpretationJob(
                id,
                userId,
                inputSource,
                inputText,
                inputObjectKeys,
                sourceMessageId,
                retriedFromJobId,
                retryDepth,
                status,
                attempts,
                lastError,
                failureReason,
                interpretationId,
                createdAt,
                chargedAt,
                queuedAt,
                startedAt,
                finishedAt,
                purpose,
                targetScheduleId,
                acceptsStepEdits,
                acceptsRenames,
                memos);
    }

    /** 보낸 앱이 그릴 줄 아는 제안. 하위 작업 고치기와 변경 제안의 새 칸을 따로 밝힌다. */
    private InterpretationJob accepting(boolean stepEdits, boolean renames) {
        return new InterpretationJob(
                id,
                userId,
                inputSource,
                inputText,
                inputObjectKeys,
                sourceMessageId,
                retriedFromJobId,
                retryDepth,
                status,
                attempts,
                lastError,
                failureReason,
                interpretationId,
                createdAt,
                chargedAt,
                queuedAt,
                startedAt,
                finishedAt,
                purpose,
                targetScheduleId,
                stepEdits,
                renames,
                inputMemos);
    }

    /**
     * 사용자가 다시 보낸 요청. 원본이 메신저에서 왔더라도 <b>직접 입력</b>이 된다 — 다시 보낸 것은
     * 제공자가 아니라 사용자이고, 원본 메시지에는 잡이 하나라는 유니크 제약이 걸려 있다.
     *
     * <p>{@code retriedFromJobId}가 무엇의 재시도인지를 남긴다. 원본은 그대로 남으므로 기록에는 두
     * 줄이 되고, 이 링크가 없으면 비슷한 원문 두 줄의 관계를 알 수 없다.
     */
    public static InterpretationJob retryOf(
            InterpretationJob original, String text, List<String> objectKeys, Instant now) {
        List<String> keys = objectKeys == null ? List.of() : List.copyOf(objectKeys);
        requireInput(text, keys, original.inputMemos());
        InterpretationInputKind inputKind =
                keys.isEmpty() ? InterpretationInputKind.TEXT : InterpretationInputKind.IMAGE;
        return pending(
                        original.userId(),
                        InterpretationSource.direct(inputKind),
                        text,
                        keys,
                        null,
                        original.id(),
                        original.retryDepth() + 1,
                        now,
                        now)
                // 다시 보내는 것은 같은 앱이다. 원본이 받던 제안은 다시 해도 받는다.
                .accepting(original.acceptsStepEdits(), original.acceptsRenames())
                // 메모는 메모장에 돌아가지 않았다. 원본이 들고 있던 것을 그대로 다시 읽는다.
                .carrying(original.inputMemos());
    }

    /**
     * 연동한 메신저에서 받아 둔 메시지 하나. 출처는 제공자 키이고, 같은 텍스트라도 자동화 설정이
     * 직접 입력과 다르다.
     *
     * <p>{@code sourceMessageId}는 그 메시지를 가리킨다 — 유니크 인덱스가 걸려 있어 같은 메시지로
     * 잡이 두 번 만들어지지 않는다.
     */
    public static InterpretationJob fromReceivedMessage(
            UUID userId, String providerKey, String text, UUID sourceMessageId, Instant now) {
        return pending(
                userId, InterpretationSource.of(providerKey), text, List.of(), sourceMessageId, null, 0, now, null);
    }

    /**
     * 무료 한도를 다 써서 붙잡아 둔 요청. <b>큐에 싣지 않는다</b> — 사용자가 풀기 전까지 아무도
     * 집지 않는다.
     *
     * <p>입력과 올린 사진을 그대로 들고 있다. 그것이 이 상태의 존재 이유다 — 사용자가 이미 다 들인
     * 것을 버리지 않는다.
     */
    public InterpretationJob held() {
        return new InterpretationJob(
                id,
                userId,
                inputSource,
                inputText,
                inputObjectKeys,
                sourceMessageId,
                retriedFromJobId,
                retryDepth,
                InterpretationJobStatus.HELD,
                attempts,
                lastError,
                failureReason,
                interpretationId,
                createdAt,
                null,
                null,
                startedAt,
                finishedAt,
                purpose,
                targetScheduleId,
                acceptsStepEdits,
                acceptsRenames,
                inputMemos);
    }

    /**
     * 붙잡아 둔 것을 다시 흘려보낸다. 시도 횟수는 0부터다 — 아직 한 번도 돌지 않았다.
     *
     * <p><b>한도는 여기서 깎인다.</b> 보낸 날이 아니라 푸는 날이다. 사용자가 8월에 보낸 것을 9월에
     * 풀면 9월의 한도가 줄어든다 — 그러지 않으면 달이 바뀔 때마다 쌓아 둔 보류가 한 달치 한도를
     * 통째로 우회한다.
     */
    public InterpretationJob resumed(Instant now) {
        return new InterpretationJob(
                id,
                userId,
                inputSource,
                inputText,
                inputObjectKeys,
                sourceMessageId,
                retriedFromJobId,
                retryDepth,
                InterpretationJobStatus.PENDING,
                0,
                null,
                null,
                null,
                createdAt,
                now,
                now,
                null,
                null,
                // 무엇을 하는 잡인지는 풀어도 같다. 비우면 붙잡혀 있던 하위 작업 나누기·분석이 메모를 일정 글로 읽는 해석이 된다.
                purpose,
                targetScheduleId,
                // 보관함에서 풀어도 보낸 앱은 같다.
                acceptsStepEdits,
                acceptsRenames,
                // 붙잡아 둔 동안 메모는 메모장이 아니라 여기 있었다. 풀면 함께 읽힌다.
                inputMemos);
    }

    private static InterpretationJob pending(
            UUID userId,
            InterpretationSource source,
            String text,
            List<String> objectKeys,
            UUID sourceMessageId,
            UUID retriedFromJobId,
            int retryDepth,
            Instant now,
            Instant chargedAt) {
        return new InterpretationJob(
                UuidV7.generate(),
                userId,
                source.value(),
                text,
                objectKeys,
                sourceMessageId,
                retriedFromJobId,
                retryDepth,
                InterpretationJobStatus.PENDING,
                0,
                null,
                null,
                null,
                now,
                chargedAt,
                now,
                null,
                null,
                InterpretationPurpose.INTERPRET,
                null);
    }

    /** 해석에 넘길 출처. 직접 입력이면 모달리티 이름이고 메신저에서 왔으면 제공자 키다. */
    public InterpretationSource source() {
        return InterpretationSource.of(inputSource);
    }
}
