package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.InterpretationApiSpec;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.job.EnqueueInterpretation;
import com.jaeychoi.omnime.domain.interpretation.job.HeldInterpretations;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobStatus;

import lombok.RequiredArgsConstructor;

/**
 * 해석을 <b>접수</b>한다. 예전에는 이 요청 안에서 AI를 부르고 결과를 돌려줬지만, 같은 파이프라인으로
 * 메신저 메시지가 들어오면서 해석을 요청 밖으로 뺐다 — 결과는 잡으로 조회하거나 SSE로 받는다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/schedule-interpretations")
public class InterpretationController implements InterpretationApiSpec {

    private final EnqueueInterpretation enqueueInterpretation;
    private final HeldInterpretations heldInterpretations;

    @Override
    @PostMapping
    public ResponseEntity<InterpretationJobResponse> interpret(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody Request request) {
        InterpretationJob job = enqueueInterpretation.enqueueUserSubmitted(
                userIdOf(accessToken),
                InterpretationEntryPoint.claimed(request.source()),
                request.text(),
                request.objectKeys());
        if (job.status() == InterpretationJobStatus.HELD) {
            // **거절이 아니라 보류다.** 사용자가 들인 것(올린 사진, 쓴 문장)은 이 잡에 그대로 남아
            // 있고, 화면은 그것을 보관함에서 다시 만난다. 402를 쓰는 이유는 막힌 것이 속도가 아니라
            // 자격이기 때문이다 — 429는 진짜 속도 제한을 위해 비워 둔다.
            return ResponseEntity.status(HttpStatus.PAYMENT_REQUIRED).body(InterpretationJobResponse.from(job));
        }
        return ResponseEntity.accepted().body(InterpretationJobResponse.from(job));
    }

    /** 붙잡아 둔 요청 목록. 보관함이 여는 유일한 조회다. */
    @Override
    @GetMapping("/held")
    public HeldInterpretationsResponse held(@AuthenticationPrincipal Jwt accessToken) {
        UUID userId = userIdOf(accessToken);
        return new HeldInterpretationsResponse(
                heldInterpretations.list(userId).stream()
                        .map(InterpretationJobResponse::from)
                        .toList(),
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
                .body(InterpretationJobResponse.from(heldInterpretations.resume(userIdOf(accessToken), id)));
    }

    /** 붙잡아 둔 요청을 버린다. <b>한도와 무관하다</b> — 마음이 바뀐 것을 못 지우면 보관함이 쓰레기가 된다. */
    @Override
    @DeleteMapping("/held/{id}")
    public ResponseEntity<Void> discard(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        heldInterpretations.discard(userIdOf(accessToken), id);
        return ResponseEntity.noContent().build();
    }

    /** 보관함 응답. {@code resetsAt}을 함께 싣는 이유는 화면이 "10월 1일에 처리할 수 있어요"를 그리기
     * 때문이고, 달의 경계는 사용자 시간대라 앱이 계산하면 어긋난다. */
    public record HeldInterpretationsResponse(List<InterpretationJobResponse> content, Instant resetsAt) {}

    /**
     * 액세스 토큰의 {@code sub}은 우리가 넣은 사용자 UUID다. {@code MeController}와 같은 방식으로 읽는다.
     */
    private static UUID userIdOf(Jwt accessToken) {
        try {
            return UUID.fromString(accessToken.getSubject());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Access token subject is not a user id", e);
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
    public record Request(String text, List<String> objectKeys, String source) {}
}
