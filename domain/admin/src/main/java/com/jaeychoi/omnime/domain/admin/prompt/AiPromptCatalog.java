package com.jaeychoi.omnime.domain.admin.prompt;

import java.util.List;
import java.util.UUID;

/**
 * 운영 콘솔의 AI 지시문 창구. {@code domain:admin}은 해석을 모르므로 판을 읽고 켜는 일은 바깥이 채운다 — 켜기의 규칙(답 모양 검사·되돌릴
 * 판 고르기)은 해석 쪽에 있다.
 */
public interface AiPromptCatalog {

    /** 열쇠마다 지금 판과 올린 판들. */
    List<AdminAiPrompt> list();

    /** 그 판의 글(조각을 푼 것, 끼우는 값은 {이름} 그대로). 없으면 404 예외다. */
    AdminAiPromptText text(String key, String version);

    AdminAiPromptActivation activate(String key, String version, UUID adminId);

    AdminAiPromptActivation rollBack(String key, UUID adminId);
}
