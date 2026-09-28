package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.config.SubmitInterpretation;
import com.jaeychoi.omnime.app.api.controller.spec.InterpretationApiSpec;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.job.HeldInterpretations;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobStatus;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationQuota;
import com.jaeychoi.omnime.support.common.CursorPage;
import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

import lombok.RequiredArgsConstructor;

/**
 * 해석을 <b>접수</b>한다. 예전에는 이 요청 안에서 AI를 부르고 결과를 돌려줬지만, 같은 파이프라인으로
 * 메신저 메시지가 들어오면서 해석을 요청 밖으로 뺐다 — 결과는 잡으로 조회하거나 SSE로 받는다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/schedule-interpretations")
public class InterpretationController implements InterpretationApiSpec {

    private final SubmitInterpretation submitInterpretation;
    private final HeldInterpretations heldInterpretations;
    private final InterpretationQuota quota;

    @Override
    @PostMapping
    public ResponseEntity<InterpretationJobResponse> interpret(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody InterpretationRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        InterpretationJob job = submitInterpretation.submit(
                userId,
                InterpretationEntryPoint.claimed(request.source()),
                request.text(),
                request.objectKeys(),
                request.memoIds(),
                Boolean.TRUE.equals(request.acceptsStepEdits()),
                Boolean.TRUE.equals(request.acceptsRenames()));
        if (job.status() == InterpretationJobStatus.HELD) {
            // **거절이 아니라 보류다.** 사용자가 들인 것(올린 사진, 쓴 문장)은 이 잡에 그대로 남아
            // 있고, 화면은 그것을 보관함에서 다시 만난다. 402를 쓰는 이유는 막힌 것이 속도가 아니라
            // 자격이기 때문이다 — 429는 진짜 속도 제한을 위해 비워 둔다.
            //
            // <b>본문은 다른 402와 같은 오류 모양이다.</b> 여기서만 잡을 실어 보내면 클라이언트가
            // 402를 한 가지로 읽지 못하고 부른 곳마다 다르게 풀어야 한다. 앱은 방금 자기가 보낸
            // 초안을 이미 손에 들고 있으므로 잡을 되돌려 받을 이유도 없다.
            throw new PlanLimitExceededException(PlanLimit.MONTHLY_INTERPRETATION_LIMIT, quota.exhaustedMessage());
        }
        return ResponseEntity.accepted().body(InterpretationJobResponse.from(job));
    }

    /**
     * 붙잡아 둔 요청 한 페이지. 보관함이 여는 유일한 조회다.
     *
     * <p><b>통째로 주지 않는다.</b> 보류는 한도를 넘긴 뒤로 쌓이기만 하고 스스로 줄지 않아 한 달에
     * 수백 건이 될 수 있다 — 한 번에 내려보내면 열리지 않는 화면이 된다.
     */
    @Override
    @GetMapping("/held")
    public HeldInterpretationsResponse held(
            @AuthenticationPrincipal Jwt accessToken,
            @RequestParam(required = false) UUID cursor,
            @RequestParam(required = false) Integer size) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        CursorPage<InterpretationJob> page = heldInterpretations.list(userId, cursor, size);
        return new HeldInterpretationsResponse(
                page.content().stream().map(HeldInterpretationResponse::from).toList(),
                page.nextCursor(),
                page.hasNext(),
                page.totalElements().orElse(null),
                heldInterpretations.resetsAt(userId));
    }

    /**
     * 붙잡아 둔 요청 하나를 다시 흘려보낸다. <b>한도가 없으면 402</b> — 풀어 봐야 곧바로 다시
     * 붙잡히므로 시도 자체를 막는다.
     */
    @Override
    @PostMapping("/held/{id}/resume")
    public ResponseEntity<InterpretationJobResponse> resume(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        return ResponseEntity.accepted()
                .body(InterpretationJobResponse.from(
                        heldInterpretations.resume(AuthenticatedUserId.of(accessToken), id)));
    }

    /** 붙잡아 둔 요청을 버린다. <b>한도와 무관하다</b> — 마음이 바뀐 것을 못 지우면 보관함이 쓰레기가 된다. */
    @Override
    @DeleteMapping("/held/{id}")
    public ResponseEntity<Void> discard(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        heldInterpretations.discard(AuthenticatedUserId.of(accessToken), id);
        return ResponseEntity.noContent().build();
    }

    /**
     * 보관함 한 페이지.
     *
     * <p>{@code resetsAt}을 함께 싣는 이유는 화면이 "10월 1일에 처리할 수 있어요"를 그리기 때문이고,
     * 기간의 경계는 사용자 시간대라 앱이 계산하면 어긋난다.
     *
     * <p>{@code totalElements}는 <b>첫 페이지에만</b> 있다. 무한 스크롤은 총 개수를 필요로 하지
     * 않지만 이 화면은 필요하다 — 목록 머리의 "3건"과 아크 위의 배지가 그 숫자이고, 지금까지 불러온
     * 만큼을 쓰면 스크롤할 때마다 숫자가 늘어난다.
     */
    public record HeldInterpretationsResponse(
            List<HeldInterpretationResponse> content,
            String nextCursor,
            boolean hasNext,
            Long totalElements,
            Instant resetsAt) {}

    /**
     * 붙잡아 둔 요청 한 건.
     *
     * <p><b>해석 결과가 아니라 아직 돌지 못한 입력이다.</b> 그래서 상태나 실패 이유 대신 사용자가
     * 들인 것을 싣는다 — 쓴 문장과 사진 몇 장. 그것이 이 목록의 존재 이유다: 사용자는 자기가 무엇을
     * 보냈는지 알아볼 수 있어야 지울지 말지를 정한다.
     *
     * <p>사진은 개수만 준다. 미리보기 주소는 만료되는 presigned GET이라 목록에 실으면 화면을 열어 둔
     * 채 시간이 지났을 때 깨진 그림이 남는다.
     *
     * <p>{@code source}는 <b>어디서 보냈는지</b>다. 스물세 건이 쌓인 사람에게는 무엇을 보냈는지만큼
     * 어느 길로 보냈는지가 그것을 알아보는 단서가 된다 — 공유 시트로 넘긴 것과 앱에서 찍은 것은
     * 같은 문장이어도 사용자의 기억 속에서 다른 사건이다.
     *
     * <p>{@code memos}는 함께 보낸 메모다. <b>보낸 순간 메모장에서 빠져 여기에만 있다</b> — 붙잡아 둔 요청을 버리면 그 글도
     * 함께 사라진다. 메모 없이 보낸 요청은 빈 배열이고, {@code text}는 직접 적은 글만이다.
     */
    public record HeldInterpretationResponse(
            UUID jobId,
            String text,
            int imageCount,
            String source,
            Instant heldAt,
            List<InterpretationMemoResponse> memos) {

        static HeldInterpretationResponse from(InterpretationJob job) {
            return new HeldInterpretationResponse(
                    job.id(),
                    job.inputText(),
                    job.inputObjectKeys().size(),
                    job.inputSource(),
                    job.createdAt(),
                    InterpretationMemoResponse.from(job.inputMemos()));
        }
    }

    /**
     * {@code text}와 {@code objectKeys}는 각각 선택이지만 적어도 하나는 있어야 한다. 스크린샷만 올리는
     * 흐름이 있어서 텍스트를 필수로 두지 않는다. 둘 다 비면 도메인이 거부한다.
     *
     * <p><b>이미지는 주소가 아니라 객체 키로 받는다</b>({@code POST /v1/assets/upload-url}이 돌려주는
     * {@code objectKey}). 읽기 주소는 만료되는 서명 주소라 잡에 담아 두면 재시도가 늦어졌을 때 이미
     * 죽은 주소로 해석을 시도한다. 주소는 해석 직전에 서버가 발급한다.
     */
    /**
     * {@code source}는 <b>공유하기로 보냈는지</b>만 말한다. 연동 출처를 자칭할 수는 없다 —
     * {@link InterpretationEntryPoint#claimed}가 그 밖의 값을 전부 앱 안 입력으로 접는다.
     */
    /**
     * <b>이름을 {@code Request}로 두지 않는다.</b> springdoc은 중첩 record를 <b>단순 이름</b>으로
     * 스키마에 올려서, 같은 이름이 둘이면 하나가 다른 하나를 덮는다. 실제로 이 저장소의 생성된
     * 스펙에서 {@code POST /v1/inquiries}가 오랫동안 해석 요청의 본문으로 적혀 있었다 — 스펙만 보고
     * 부르면 400을 받는데, 생성물이라 사람이 손으로 고칠 수도 없다.
     */
    /**
     * {@code acceptsStepEdits}는 보낸 앱이 <b>하위 작업을 고치는 제안을 그릴 줄 안다</b>는 표시다. 옛 앱은 이 칸을
     * 보내지 않고, 그 요청에서는 "하위 작업 추가해 줘"가 제안이 되지 않는다 — 모르는 제안은 옛 앱에서 빈 새
     * 일정으로 읽혀 목록에서 조용히 빠지고, 제안은 영원히 대기로 남는다.
     *
     * <p>{@code acceptsRenames}는 보낸 앱이 <b>변경 제안의 새 칸</b>(응답의 {@code timeShiftMinutes}·{@code newTitle}·
     * {@code newCategoryId}·{@code categoryNotFound})을 그릴 줄 안다는 표시다. 이름은 제목·종류만 가리던 때의 것이다.
     * 보내지 않으면 "30분 뒤로"의 분 이동과 "치과를 스케일링으로 바꿔줘"의 제목·종류가 빠지고, 그것만 말한 요청은 제안이
     * 되지 않는다({@code NOTHING_TO_CHANGE}) — 옛 앱은 이 칸들을 몰라 "바뀌는 것 없음" 카드를 그린다.
     */
    /**
     * {@code memoIds}는 함께 보낼 메모장 메모다. 보내면 메모장에서 빠지고 글은 이 요청이 들고 간다 — 한도에 걸려 붙잡혀도
     * 메모장으로 돌아가지 않는다. 메모만 보내도 된다(글·사진·메모 중 하나). 하나라도 메모장에 없으면 409
     * {@code MEMO_ALREADY_SENT}이고 아무것도 빼지 않는다.
     */
    public record InterpretationRequest(
            String text,
            List<String> objectKeys,
            String source,
            Boolean acceptsStepEdits,
            Boolean acceptsRenames,
            List<UUID> memoIds) {

        /** 메모 칸이 생기기 전의 모양. */
        public InterpretationRequest(
                String text, List<String> objectKeys, String source, Boolean acceptsStepEdits, Boolean acceptsRenames) {
            this(text, objectKeys, source, acceptsStepEdits, acceptsRenames, null);
        }
    }
}
