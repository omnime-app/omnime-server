package com.jaeychoi.omnime.domain.assistant;

import java.util.List;
import java.util.Optional;

import com.jaeychoi.omnime.domain.assistant.tool.RunTrail;

/**
 * 끝 답을 내보내기 전에 이 실행이 실제로 만든 것과 맞춰 본다. 어긋나면 모델에게 줄 한 줄을 돌려주고, 실행은 그 한 줄을 붙여 한 번만 다시
 * 묻는다.
 *
 * <p>무엇이 어긋남인지는 말을 아는 쪽(조립)이 정한다 — 여기는 다시 묻는 틀만 둔다.
 */
public interface AnswerCheck {
    /**
     * @param answer 모델의 끝 답
     * @param madeThisRun 이 실행 동안(맡긴 에이전트 것까지) 도구가 만든 것
     */
    Optional<String> correctionOf(String answer, List<RunTrail.Produced> madeThisRun);

    AnswerCheck NONE = (answer, madeThisRun) -> Optional.empty();
}
