package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.List;

import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationImage;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationImageResolver;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;

import lombok.RequiredArgsConstructor;

/**
 * 이 실행의 요청에 올린 사진 — 제안의 근거로 붙인다(사진으로 만든 일정에서 그 사진으로 돌아갈 수 있게, 해석 길과 같다). 작업 행의 사진
 * 열쇠로만 푼다 — 모델이 정하지 않는다. 사진이 없거나 요청이 없는 실행(시험)이면 비어 있다.
 */
@RequiredArgsConstructor
public final class TurnPhotos {
    private final InterpretationJobRepository jobs;
    private final InterpretationImageResolver images;

    List<InterpretationImage> of(ToolContext context) {
        return context.requestId()
                .flatMap(id -> jobs.findByIdAndUserId(id, context.principal().userId()))
                .map(InterpretationJob::objectKeys)
                .filter(keys -> !keys.isEmpty())
                .map(keys -> images.resolve(context.principal().userId(), keys))
                .orElse(List.of());
    }
}
