package com.jaeychoi.omnime.app.api.controller;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.InterpretationApiSpec;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.job.EnqueueInterpretation;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;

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

    @Override
    @PostMapping
    public ResponseEntity<InterpretationJobResponse> interpret(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody Request request) {
        InterpretationJob job = enqueueInterpretation.enqueueUserSubmitted(
                userIdOf(accessToken),
                InterpretationEntryPoint.claimed(request.source()),
                request.text(),
                request.objectKeys());
        return ResponseEntity.accepted().body(InterpretationJobResponse.from(job));
    }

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
