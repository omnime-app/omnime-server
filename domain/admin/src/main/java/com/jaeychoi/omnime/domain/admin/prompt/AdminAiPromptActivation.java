package com.jaeychoi.omnime.domain.admin.prompt;

import java.time.Instant;
import java.util.UUID;

/**
 * 켠 기록 한 줄.
 *
 * @param changed 이번에 새로 켰는가. 이미 켜진 판을 다시 켜면 거짓이고 그때의 기록을 돌려준다
 */
public record AdminAiPromptActivation(UUID id, String key, String version, Instant activatedAt, boolean changed) {}
