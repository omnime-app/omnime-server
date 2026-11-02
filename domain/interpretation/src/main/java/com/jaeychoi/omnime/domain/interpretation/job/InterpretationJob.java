package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationInputKind;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationInputRequiredException;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationSource;
import com.jaeychoi.omnime.domain.interpretation.ai.UserCorrection;
import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 아직 해석되지 않은 입력 한 건. 수신과 해석 사이에 이 줄이 생기면서 둘이 같은 요청 안에 묶여 있지
 * 않아도 된다 — Slack의 3초 제한 안에서 끝나야 하는 것은 저장과 이 잡 하나를 남기는 것까지다.
 *
 * <p><b>이미지는 주소가 아니라 객체 키로 들고 있다.</b> 읽기 주소는 만료되는 presigned GET이라
 * (기본 1시간) 잡에 넣어 두면 재시도가 늦어졌을 때 이미 죽은 주소로 해석을 시도한다. 주소는 실행
 * 시점에 {@link InterpretationImageResolver}가 발급한다.
 *
 * <p><b>입력은 말의 목록이다</b>({@link InterpretationMessage}). 한 요청이 여러 번 보낸 말을 한 묶음으로 담을 수 있고, 글·
 * 사진·메모는 그것을 보낸 말에 달려 있다. AI 대화에서 앞의 요청을 읽는 동안 보낸 말이 그렇게 모인다({@link #conversational}).
 *
 * <p><b>모달리티를 따로 들고 있지 않다.</b> 텍스트인지 이미지인지는 객체 키 배열이 비었는지 하나로
 * 정해지고, 그 판정은 {@code inputKindOf}에만 있다. 컬럼을 하나 더 두면 두 값이 어긋날 수 있고, 어긋나면
 * 어느 쪽이 맞는지 알 방법이 없다.
 */
public record InterpretationJob(
        UUID id,
        UUID userId,
        String inputSource,
        /**
         * 이 요청에 담긴 말. <b>보낸 차례</b>이고 적어도 하나다. 사진·메모도 말마다 따로 들고 있다 — 누가 언제 무엇을 함께
         * 보냈는지가 그 말을 읽는 기준(보낸 때)과 함께 남아야 한다.
         */
        List<InterpretationMessage> messages,
        /**
         * 메신저에서 왔으면 그 연동·방·묶음({@link RoomOrigin}). 사용자가 보낸 요청(앱 안 입력·공유하기·재시도·분석)에는 없다.
         */
        RoomOrigin roomOrigin,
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
         * 분석할 대상 일정. {@link InterpretationPurpose#ANALYZE}에만 있다.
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
         * 이 요청이 이어 찾은 앞 요청(사진 이어 찾기, 2026-11-02). 앞 요청의 사진·글을 다시 읽고 {@link #continueAfter} 이후만 찾는다. 한 요청은
         * 한 번만 이어 찾을 수 있다 — 유일 색인이 지킨다. 이어 찾기가 아니면 비어 있다.
         */
        UUID continuesRequestId,
        /**
         * 이 요청이 사진에서 다 만들지 못하고 남긴 데의 기준 — 마지막으로 만든 카드의 시작(종일은 그날 0시). 이어 찾는 요청은 이 시각 이후만
         * 찾는다. 사진이 붙은 요청의 묶음 제안이 "더 있음"으로 끝났을 때만 있다.
         */
        Instant continueAfter) {

    public InterpretationJob {
        if (messages == null || messages.isEmpty()) {
            throw new IllegalArgumentException("Interpretation job needs at least one message");
        }
        messages = List.copyOf(messages);
        purpose = purpose == null ? InterpretationPurpose.INTERPRET : purpose;
    }

    /**
     * 이미 있는 일정 하나를 <b>분석해 달라</b>는 요청. 글은 요청할 때 읽은 메모이고(요금제 글자 수에서 자른 것) <b>비어 있어도
     * 된다</b> — 제목·시각·종류만으로도 하위 작업을 나누거나 제목을 고칠 수 있다. 제목·시각 같은 나머지는 워커가 돌 때 일정에서
     * 다시 읽는다. 메모는 말 하나의 글로 들고, 비었으면 글 없는 말 하나다.
     *
     * <p>출처는 직접 입력이다. 분석 제안은 새 앱만 그리므로 하위 작업 고치기·새 칸을 받는다고 적어 둔다.
     */
    public static InterpretationJob analysis(UUID userId, UUID scheduleId, String notes, Instant now) {
        return pending(
                        userId,
                        InterpretationSource.userSubmitted(
                                InterpretationEntryPoint.DIRECT, InterpretationInputKind.TEXT),
                        List.of(InterpretationMessage.ofText(notes == null || notes.isBlank() ? null : notes, now)),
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
                messages,
                roomOrigin,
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
                continuesRequestId,
                continueAfter);
    }

    /**
     * 사용자가 스스로 보낸 말 하나로 여는 요청. 앱 안에서 쓴 것과 공유 시트로 보낸 것이 여기로 함께 들어오고,
     * {@code entryPoint}가 그 둘을 가른다. <b>요청이 생긴 때는 그 말을 보낸 때다.</b>
     *
     * <p>글·사진·메모 중 <b>하나는</b> 있어야 한다 — 메모만 골라 보내는 흐름이 있다. 메모는 메모장에서 이미 빠진 사본이다.
     * 가져오는 일은 부르는 쪽이 한다 — 이 모듈은 메모장을 모른다.
     *
     * @param acceptsStepEdits 보낸 앱이 하위 작업을 고치는 제안을 그릴 줄 안다고 밝혔다
     * @param acceptsRenames 보낸 앱이 변경 제안의 새 칸(분 이동·새 제목·종류)을 그릴 줄 안다고 밝혔다. 이름은 제목·종류만
     *     가리던 때의 것이다
     */
    public static InterpretationJob userSubmitted(
            UUID userId,
            InterpretationEntryPoint entryPoint,
            InterpretationMessage message,
            boolean acceptsStepEdits,
            boolean acceptsRenames) {
        if (message.isEmpty()) {
            throw new InterpretationInputRequiredException();
        }
        return pending(
                        userId,
                        InterpretationSource.userSubmitted(entryPoint, inputKindOf(message.objectKeys())),
                        List.of(message),
                        null,
                        null,
                        0,
                        message.sentAt(),
                        message.sentAt())
                .accepting(acceptsStepEdits, acceptsRenames);
    }

    /**
     * 앞 요청을 <b>이어 찾는</b> 요청(사진 이어 찾기, 2026-11-02). 말 하나에 글은 없고 앞 요청의 사진 열쇠만 옮겨 담는다 — 대화 턴에 "사진 N장"이
     * 보이고, 제안의 근거 사진도 같은 사진이다. 모델이 읽는 글은 실행할 때 앞 요청(사슬의 맨 앞)의 말에서 다시 만든다. 앱 안에서 누른 버튼이라
     * 직접 입력이다.
     *
     * @param original 이어 찾을 요청. 이 사람의 것이고 기준({@link #continueAfter})이 있는지는 부르는 쪽이 이미 봤다
     */
    public static InterpretationJob continuing(
            InterpretationJob original,
            UUID clientMessageId,
            Optional<DeviceContext> device,
            Instant now,
            boolean acceptsStepEdits,
            boolean acceptsRenames) {
        InterpretationMessage message = new InterpretationMessage(
                clientMessageId, null, original.objectKeys(), List.of(), now, null, List.of(), device);
        return userSubmitted(
                        original.userId(), InterpretationEntryPoint.DIRECT, message, acceptsStepEdits, acceptsRenames)
                .continuingFrom(original.id());
    }

    /** 앞 요청을 이어 찾는다고 적는다. 기준은 실행할 때 그 요청의 {@link #continueAfter}에서 읽는다. */
    private InterpretationJob continuingFrom(UUID requestId) {
        return new InterpretationJob(
                id,
                userId,
                inputSource,
                messages,
                roomOrigin,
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
                requestId,
                null);
    }

    /** 앞 요청을 이어 찾는 요청인가. 이어 찾기는 제 묶음이다 — 기다리는 묶음에 붙지도, 다른 말을 받지도 않는다. */
    public boolean continuation() {
        return continuesRequestId != null;
    }

    /** 사진이 한 장이라도 있으면 이미지 입력이다. 모달리티를 따로 들지 않는 까닭은 이 타입의 머리에 적어 뒀다. */
    private static InterpretationInputKind inputKindOf(List<String> objectKeys) {
        return objectKeys.isEmpty() ? InterpretationInputKind.TEXT : InterpretationInputKind.IMAGE;
    }

    /** 보낸 앱이 그릴 줄 아는 제안. 하위 작업 고치기와 변경 제안의 새 칸을 따로 밝힌다. */
    private InterpretationJob accepting(boolean stepEdits, boolean renames) {
        return new InterpretationJob(
                id,
                userId,
                inputSource,
                messages,
                roomOrigin,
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
                continuesRequestId,
                continueAfter);
    }

    /**
     * 사용자가 다시 보낸 요청. 원본이 메신저에서 왔더라도 <b>직접 입력</b>이 된다 — 다시 보낸 것은
     * 제공자가 아니라 사용자이고, 받아 둔 메시지에는 잡이 하나라는 유니크 제약이 걸려 있다(옮겨 담는 말은 방 글의 표식을 뗀다).
     *
     * <p>{@code retriedFromJobId}가 무엇의 재시도인지를 남긴다. 원본은 그대로 남으므로 기록에는 두
     * 줄이 되고, 이 링크가 없으면 비슷한 원문 두 줄의 관계를 알 수 없다.
     *
     * <p><b>원본의 말을 그대로 옮기고, 덧붙인 설명은 새 말 하나로 뒤에 붙인다.</b> 원문 글에 이어 붙이던 시절에는 덧붙인 한 줄이
     * 원문을 보낸 때를 기준으로 읽혔다 — 사흘 뒤에 다시 보내며 적은 "내일"은 사흘 뒤의 다음 날이다. 새 말은 다시 보낸 때에
     * 보낸 것이고 {@link com.jaeychoi.omnime.domain.interpretation.ai.UserCorrection}의 표식을 단다 — 표식이 없으면 모델이
     * 교정으로 읽지 않는다. 메모는 메모장에 돌아가지 않았으므로 원본의 말에 든 그대로 다시 읽힌다.
     *
     * @param correction 다시 보내며 적은 한 줄. 없으면 원본을 그대로 다시 읽는다
     */
    public static InterpretationJob retryOf(InterpretationJob original, String correction, Instant now) {
        List<InterpretationMessage> messages = new ArrayList<>(
                original.messages().stream().map(InterpretationMessage::resent).toList());
        if (correction != null && !correction.isBlank()) {
            messages.add(InterpretationMessage.ofText(UserCorrection.appendTo(null, correction), now));
        }
        if (messages.stream().allMatch(InterpretationMessage::isEmpty)) {
            throw new InterpretationInputRequiredException();
        }
        InterpretationJob retry = pending(
                        original.userId(),
                        InterpretationSource.direct(inputKindOf(original.objectKeys())),
                        messages,
                        null,
                        original.id(),
                        original.retryDepth() + 1,
                        now,
                        now)
                // 다시 보내는 것은 같은 앱이다. 원본이 받던 제안은 다시 해도 받는다.
                .accepting(original.acceptsStepEdits(), original.acceptsRenames());
        // 이어 찾기를 다시 보내면 같은 앞 요청을 잇는다 — 끊으면 기준 없이 사진 전체를 다시 읽어 앞 턴이 만든 카드를 또 만든다. 한 요청은 한 번만
        // 이어 찾으므로 원본이 실패로 끝나 자리를 비웠을 때만 저장된다(부르는 쪽이 먼저 보고, 마지막은 유일 색인). 앞 요청이 지워져 비었으면 보통
        // 사진 요청이다.
        return original.continuation() ? retry.continuingFrom(original.continuesRequestId()) : retry;
    }

    /**
     * 연동한 메신저 방에 올라온 글. 출처는 제공자 키이고, 같은 텍스트라도 자동화 설정이 직접 입력과 다르다.
     *
     * <p>방 묶음에서 왔으면 <b>묶음의 글 전부</b>를 올라온 차례로 담는다 — 여러 사람이 주고받은 말의 결론은 한 번에 읽어야 보인다.
     * 연동 하나가 읽어 온 글(네이버 밴드)은 글 하나다. 말마다 방에 올라온 시각과 받아 둔 메시지({@link RoomPost})를 든다.
     *
     * <p>같은 글·같은 묶음으로 잡이 두 번 생기지 않는다 — 받아 둔 메시지는 요청 하나에만 담기고, 묶음은 받는 사람(연동)마다 하나다.
     * 둘 다 유니크 인덱스가 지킨다.
     */
    public static InterpretationJob fromRoom(
            UUID userId, String providerKey, RoomOrigin origin, List<InterpretationMessage> posts, Instant now) {
        if (posts.stream().anyMatch(post -> post.post() == null)) {
            throw new IllegalArgumentException("Every message of a room job must be a room post");
        }
        return pending(userId, InterpretationSource.of(providerKey), posts, origin, null, 0, now, null);
    }

    /**
     * 무료 한도를 다 써서 붙잡아 둔 요청. <b>큐에 싣지 않는다</b> — 사용자가 풀기 전까지 아무도
     * 집지 않는다.
     *
     * <p>말과 올린 사진·메모를 그대로 들고 있다. 그것이 이 상태의 존재 이유다 — 사용자가 이미 다 들인
     * 것을 버리지 않는다. 메모는 메모장이 아니라 여기 있다(메모장과 보관함의 역할 분리).
     */
    public InterpretationJob held() {
        return new InterpretationJob(
                id,
                userId,
                inputSource,
                messages,
                roomOrigin,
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
                continuesRequestId,
                continueAfter);
    }

    /**
     * AI 대화로 보낸 요청인지. <b>한 사람의 대화 요청은 하나씩, 보낸 차례로 읽힌다</b> — 앞의 것을 읽는 동안 보낸 말은 따로
     * 읽히지 않고 기다리는 묶음({@link InterpretationJobStatus#WAITING})에 모였다가, 앞의 것이 끝나면 한 번에 간다.
     *
     * <p>앱 안에서 사용자가 보낸 해석(글·사진·음성, 함께 고른 메모)만이다. 나머지는 모이지도 줄을 막지도 않는다.
     *
     * <ul>
     *   <li>공유하기 — 다른 앱에서 넘긴 한 건이다. 대화 중에 끼어든 것이 아니다
     *   <li>메신저 — 사용자가 보낸 것이 아니다. 단톡방이 바쁘다고 사용자의 대화가 밀리면 안 된다
     *   <li>분석 — 일정 화면의 버튼이다. 대화의 말이 아니다
     *   <li>다시 보내기 — 끝난 요청 하나를 되묻는 것이다. 원본의 말을 옮겨 담아 이미 제 묶음이 있다
     * </ul>
     *
     * <p>저장소가 같은 판정을 SQL로 한 번 더 한다({@link InterpretationJobRepository#hasConversationInFlight}). 여기를 고치면
     * 거기도 함께 고친다.
     */
    public boolean conversational() {
        return purpose == InterpretationPurpose.INTERPRET
                && retriedFromJobId == null
                && roomOrigin == null
                && source().inApp();
    }

    /**
     * AI 대화 화면에 <b>한 턴으로 보이는</b> 요청인지. 대화 화면에는 사용자가 그 화면에서 한 일만 보인다 — 대화 요청
     * ({@link #conversational}: 글·사진·음성·함께 고른 메모. 기다리는 묶음과 붙잡힌 것도 든다)과 일정 화면의 "AI 분석" 버튼
     * ({@link InterpretationPurpose#ANALYZE})이다. 분석은 줄을 서지 않지만 그 답이 대화 화면에 온다.
     *
     * <p>빠지는 것은 {@link #conversational}에서 빠지는 것과 같다.
     *
     * <ul>
     *   <li>공유하기·메신저 — 대화 화면에서 보낸 것이 아니다. 기록 화면에 남는다
     *   <li>다시 보내기 — 기록 화면에서 끝난 요청 하나를 되묻는 것이다. 원본은 이미 제 턴으로 보인다
     * </ul>
     *
     * <p>저장소가 같은 판정을 SQL로 한 번 더 한다({@link InterpretationJobRepository#findConversationPage}). 여기를 고치면
     * 거기도 함께 고친다.
     */
    /**
     * AI 대화 화면에 턴으로 보이는가 — {@link #inConversation}(대화 화면에서 보낸 것·분석)에 <b>공유하기</b>를 더한 것(2026-10-28,
     * 기획 Q3). 공유는 묶음({@link #inConversation})에는 들지 않는다 — 공유를 읽는 동안 대화의 말이 기다리지 않는다.
     */
    public boolean shownInConversation() {
        return inConversation()
                || (retriedFromJobId == null
                        && roomOrigin == null
                        && purpose == InterpretationPurpose.INTERPRET
                        && source().isShare());
    }

    public boolean inConversation() {
        return retriedFromJobId == null
                && roomOrigin == null
                && (purpose == InterpretationPurpose.ANALYZE
                        || (purpose == InterpretationPurpose.INTERPRET && source().inApp()));
    }

    /**
     * 앞의 대화 요청을 읽는 동안 보낸 말이라 <b>기다리는 묶음</b>으로 둔다. 큐에 싣지 않는다 — 앞의 것이 끝나면 올라선다.
     *
     * <p>한도는 이미 깎은 그대로다(묶음이 생길 때 깎는다). {@code queuedAt}은 비운다 — 시간 예산은 올라설 때부터 잰다.
     */
    public InterpretationJob waiting() {
        return new InterpretationJob(
                id,
                userId,
                inputSource,
                messages,
                roomOrigin,
                retriedFromJobId,
                retryDepth,
                InterpretationJobStatus.WAITING,
                attempts,
                lastError,
                failureReason,
                interpretationId,
                createdAt,
                chargedAt,
                null,
                startedAt,
                finishedAt,
                purpose,
                targetScheduleId,
                acceptsStepEdits,
                acceptsRenames,
                continuesRequestId,
                continueAfter);
    }

    /**
     * 이 묶음에 {@code entryPoint}로 보낸 말을 더 붙일 수 있는지 — 기다리는 묶음이고 <b>같은 문</b>으로 들어온 말이다.
     *
     * <p>문(앱에서 적은 것·말로 한 것)이 다르면 붙이지 않고 새 묶음을 연다. 요청 하나는 출처 하나를 들고, 자동화 모드와 글자 수
     * 셈이 그 출처로 갈린다 — 음성에만 다른 모드를 걸 수 있고, 받아쓴 글은 글자 수에 세지 않는다. 섞으면 말 하나가 남의 모드로
     * 처리되거나 셈이 어긋난다. 앱에서 적은 글과 사진은 같은 문이라 함께 모인다. 이어 찾는 요청은 제 묶음이라 받지 않는다.
     */
    public boolean gathers(InterpretationEntryPoint entryPoint) {
        return status == InterpretationJobStatus.WAITING
                && !continuation()
                && (entryPoint == InterpretationEntryPoint.VOICE) == source().isVoice();
    }

    /**
     * 기다리는 묶음에 말 하나를 더 붙인다. 한도는 깎지 않는다 — 묶음 하나가 모델 호출 한 번이다.
     *
     * <p>앱에서 적은 글 묶음에 사진이 붙으면 출처가 사진이 된다. 모달리티는 사진이 하나라도 있는지로 정해진다는 이 타입의 규칙
     * 그대로다. 음성 묶음은 음성 그대로다.
     */
    public InterpretationJob gathering(InterpretationMessage message) {
        if (status != InterpretationJobStatus.WAITING) {
            throw new IllegalStateException("Only a waiting bundle gathers messages: " + status);
        }
        List<InterpretationMessage> gathered = new ArrayList<>(messages);
        gathered.add(message);
        List<String> gatheredKeys =
                gathered.stream().flatMap(each -> each.objectKeys().stream()).toList();
        String gatheredSource = source().isVoice()
                ? inputSource
                : InterpretationSource.direct(inputKindOf(gatheredKeys)).value();
        return new InterpretationJob(
                id,
                userId,
                gatheredSource,
                gathered,
                roomOrigin,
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
                continuesRequestId,
                continueAfter);
    }

    /**
     * 붙잡아 둔 것을 다시 흘려보낸다. 시도 횟수는 0부터다 — 아직 한 번도 돌지 않았다.
     *
     * <p><b>한도는 여기서 깎인다.</b> 보낸 날이 아니라 푸는 날이다. 사용자가 8월에 보낸 것을 9월에
     * 풀면 9월의 한도가 줄어든다 — 그러지 않으면 달이 바뀔 때마다 쌓아 둔 보류가 한 달치 한도를
     * 통째로 우회한다.
     *
     * <p>말은 그대로다. 보낸 때도 처음 보낸 때 그대로라, 8월에 보낸 "내일"은 풀어도 8월의 다음 날로 읽힌다.
     */
    public InterpretationJob resumed(Instant now) {
        return new InterpretationJob(
                id,
                userId,
                inputSource,
                messages,
                roomOrigin,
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
                // 무엇을 하는 잡인지는 풀어도 같다. 비우면 붙잡혀 있던 분석이 메모를 일정 글로 읽는 해석이 된다.
                purpose,
                targetScheduleId,
                // 보관함에서 풀어도 보낸 앱은 같다.
                acceptsStepEdits,
                acceptsRenames,
                continuesRequestId,
                continueAfter);
    }

    private static InterpretationJob pending(
            UUID userId,
            InterpretationSource source,
            List<InterpretationMessage> messages,
            RoomOrigin roomOrigin,
            UUID retriedFromJobId,
            int retryDepth,
            Instant now,
            Instant chargedAt) {
        return new InterpretationJob(
                UuidV7.generate(),
                userId,
                source.value(),
                messages,
                roomOrigin,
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
                null,
                false,
                false,
                null,
                null);
    }

    /** 해석에 넘길 출처. 직접 입력이면 모달리티 이름이고 메신저에서 왔으면 제공자 키다. */
    public InterpretationSource source() {
        return InterpretationSource.of(inputSource);
    }

    /** 이 요청이 올린 사진 전부. 말의 차례대로, 한 말 안에서는 올린 차례대로다. */
    public List<String> objectKeys() {
        return messages.stream()
                .flatMap(message -> message.objectKeys().stream())
                .toList();
    }
}
