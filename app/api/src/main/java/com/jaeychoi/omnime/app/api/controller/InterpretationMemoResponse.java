package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.List;

import com.jaeychoi.omnime.domain.interpretation.ai.WrittenNote;

/**
 * 요청에 함께 보낸 메모 한 장 — 글과 쓴 시각. 보관함과 기록이 "메모 2개"와 그 글을 그린다.
 *
 * <p><b>메모장의 메모가 아니다.</b> 보내는 순간 메모장에서 빠져 이 요청이 들고 있는 사본이라 메모 id가 없다 — 가리킬 메모가
 * 이미 없다.
 */
public record InterpretationMemoResponse(String text, Instant writtenAt) {

    static List<InterpretationMemoResponse> from(List<WrittenNote> memos) {
        return memos.stream()
                .map(memo -> new InterpretationMemoResponse(memo.text(), memo.writtenAt()))
                .toList();
    }
}
