package com.jaeychoi.omnime.domain.interpretation.ai;

import java.net.URI;
import java.util.List;
import java.util.Optional;

import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCaller;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiTask;

/**
 * 모델에 보낼 것.
 *
 * <p>{@code caller}는 이 호출이 누구 몫인지다. 모델에는 가지 않고 사용량 장부에만 쓰인다. 비어 있으면
 * 장부에 남지 않는다 — 시험과 측정에서 쓰는 모양이다.
 *
 * <p>{@code task}는 어느 지시문의 호출인지다. 제공자가 이것으로 쓸 모델을 고른다. 적지 않으면 추가 지시문으로 본다 —
 * 시험과 측정이 쓰는 모양이고, 운영의 호출 자리는 모두 적는다.
 */
public record AiRequest(String systemPrompt, String text, List<URI> imageUrls, Optional<AiCaller> caller, AiTask task) {
    public AiRequest {
        imageUrls = imageUrls == null ? List.of() : List.copyOf(imageUrls);
        caller = caller == null ? Optional.empty() : caller;
        task = task == null ? AiTask.CREATE : task;
    }

    public AiRequest(String systemPrompt, String text, List<URI> imageUrls) {
        this(systemPrompt, text, imageUrls, Optional.empty(), AiTask.CREATE);
    }

    public AiRequest(String systemPrompt, String text, List<URI> imageUrls, AiCaller caller) {
        this(systemPrompt, text, imageUrls, Optional.of(caller), AiTask.CREATE);
    }

    public AiRequest(String systemPrompt, String text, List<URI> imageUrls, AiCaller caller, AiTask task) {
        this(systemPrompt, text, imageUrls, Optional.of(caller), task);
    }
}
