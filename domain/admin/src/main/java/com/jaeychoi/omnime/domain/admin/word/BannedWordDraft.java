package com.jaeychoi.omnime.domain.admin.word;

/**
 * 넣을 낱말 하나. 저장소가 정리(띄어쓰기·문장부호를 빼고 소문자로)해서 넣는다.
 *
 * @param category {@code PROFANITY}·{@code SEXUAL}·{@code HATE}·{@code SPAM}·{@code OTHER}. 비우면 {@code OTHER}
 */
public record BannedWordDraft(String word, String category) {}
