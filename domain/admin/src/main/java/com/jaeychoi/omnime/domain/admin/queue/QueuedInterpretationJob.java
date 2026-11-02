package com.jaeychoi.omnime.domain.admin.queue;

import java.time.Instant;
import java.util.UUID;

/**
 * 해석 잡 큐의 한 줄. <b>글이 없다</b> — 메시지·사진·오류 글({@code last_error})은 싣지 않고 id·상태·시각·횟수만이다. 값은
 * {@code domain:interpretation}의 열거 이름 그대로 글자로 든다(도메인끼리 잇지 않는다).
 *
 * @param userId 요청한 회원(콘솔이 회원 상세로 넘어간다)
 * @param inputSource 들어온 길 — {@code TEXT}·{@code IMAGE}·{@code MESSENGER} …
 * @param purpose 무엇을 하려던 요청인가. 옛 잡은 비어 있다
 * @param queuedAt 기다리기 시작한 때
 * @param startedAt 도는 잡이면 집은 때
 * @param retryDepth 다시 보내기로 생긴 잡이면 몇 번째인가(처음 잡은 0)
 * @param stuck 정해진 시간({@code admin.ops-snapshot.interpretation-stuck-after})보다 오래 도는 중이다
 */
public record QueuedInterpretationJob(
        UUID id,
        UUID userId,
        String status,
        String inputSource,
        String purpose,
        Instant queuedAt,
        Instant startedAt,
        int attempts,
        int retryDepth,
        boolean stuck) {}
