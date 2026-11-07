package com.jaeychoi.omnime.domain.assistant.tool;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;

/**
 * 도구 호출 하나가 누구의 어느 대화에서 왔나. 서버가 만든다 — 모델 입력에서 오지 않는다.
 *
 * @param depth 맡기기의 깊이. 안내 에이전트가 0, 그가 맡긴 전문 에이전트가 1
 * @param turnText 이번 턴에 모델이 받은 사람의 말 — 고른 자리의 참조·메모 줄·사진 수 같은 표식이 붙어 있다. 도구가 "사람이 이렇게 말했나"를
 *     볼 때 쓴다(음력·투표 답·근무 이름)
 * @param original 이번 턴에 사람이 한 말 그대로 — 제안의 원문으로 남아 요청 기록·모임 카드 인용에 보인다. 모델에게 준 포장(영어 안내·시각·따옴표·
 *     참조 표식)을 싣지 않는다(2026-11-07: 메신저 방 제안의 인용에 "Messages from a messenger room…"이 그대로 보였다). 맡긴 에이전트가 받은 일 글이
 *     아니다
 * @param source 들어온 출처 값(공유하기·음성·메신저 제공자). 자동화 설정이 출처 단위라 제안이 쓴다
 * @param trail 이 실행이 만든 것
 * @param requestId 이 턴을 낳은 요청(작업) — 진행 알림이 앱의 어느 말풍선 것인지 가리킨다. 시험에는 없다
 * @param deadline 이 실행이 멈춰야 하는 때. 맡긴 에이전트는 맡긴 쪽의 남은 시간 안에서 돈다
 * @param images 이번 턴에 사람이 올린 사진(읽기용 주소). 맡긴 에이전트도 같은 사진을 본다. 대화에는 남기지 않는다 — 주소가 곧 만료된다
 * @param device 이번 턴에 앱이 실은 기기 문맥(기기 설정 등). 맡긴 에이전트도 같은 것을 본다. 싣지 않은 턴(메신저·분석·옛 앱)은 비어 있다
 * @param taint 이번 턴이 남의 글을 읽었다는 표시({@link TurnTaint}). 턴마다 새로 만들고 맡긴 에이전트와 함께 쓴다
 * @param meter 이번 턴이 쓴 모델 부르기·도구 호출({@link TurnMeter}). 턴마다 새로 만들고 맡긴 에이전트와 함께 쓴다
 * @param continuation 사진 이어 찾기의 기준({@link TurnContinuation}) — 찾을 첫 시각과 이번 턴이 만든 데까지. 턴마다 새로 만들고 맡긴 에이전트와
 *     함께 쓴다
 * @param photos 이번 턴에 앞 사진 보기로 꺼낸 사진({@link TurnPhotos}). 턴마다 새로 만들고 맡긴 에이전트와 함께 쓴다
 */
public record ToolContext(
        AgentPrincipal principal,
        UUID conversationId,
        String agentKey,
        int depth,
        String turnText,
        String original,
        Optional<String> source,
        RunTrail trail,
        Optional<UUID> requestId,
        Optional<Instant> deadline,
        List<URI> images,
        Optional<TurnDevice> device,
        TurnTaint taint,
        TurnMeter meter,
        TurnContinuation continuation,
        TurnPhotos photos) {
    public ToolContext {
        Objects.requireNonNull(principal, "principal");
        Objects.requireNonNull(conversationId, "conversationId");
        Objects.requireNonNull(agentKey, "agentKey");
        turnText = turnText == null ? "" : turnText;
        original = original == null ? "" : original;
        source = source == null ? Optional.empty() : source;
        trail = trail == null ? new RunTrail() : trail;
        requestId = requestId == null ? Optional.empty() : requestId;
        deadline = deadline == null ? Optional.empty() : deadline;
        images = images == null ? List.of() : List.copyOf(images);
        device = device == null ? Optional.empty() : device;
        taint = taint == null ? new TurnTaint() : taint;
        meter = meter == null ? new TurnMeter(UUID.randomUUID()) : meter;
        continuation = continuation == null ? new TurnContinuation() : continuation;
        photos = photos == null ? new TurnPhotos() : photos;
    }

    /** 모델에게 실을 사진 — 이번 말에 올린 것 뒤에 이번 턴에 꺼낸 앞 사진. */
    public List<URI> allImages() {
        List<URI> added = photos.added();
        if (added.isEmpty()) {
            return images;
        }
        List<URI> all = new java.util.ArrayList<>(images);
        all.addAll(added);
        return List.copyOf(all);
    }

    /** 이번 턴의 모델이 남의 글을 읽었는가 — 그러면 바로 하기는 모두 카드이고 카드 없는 쓰기는 막는다. */
    public boolean tainted() {
        return taint.marked();
    }

    /** 이번 턴에 대상을 뜻으로 골랐을 수 있는가({@link TurnTaint#guessed}) — 그러면 바로 하기는 모두 카드다. */
    public boolean guessedTarget() {
        return taint.guessed();
    }

    public static ToolContext root(AgentPrincipal principal, UUID conversationId, String agentKey) {
        return new ToolContext(
                principal,
                conversationId,
                agentKey,
                0,
                "",
                "",
                Optional.empty(),
                new RunTrail(),
                Optional.empty(),
                Optional.empty(),
                List.of(),
                Optional.empty(),
                new TurnTaint(),
                null,
                null,
                null);
    }

    /** 표식 없는 말만 있는 턴(시험·메신저 아닌 짧은 길) — 모델이 받은 글이 곧 사람이 한 말이다. */
    public ToolContext forTurn(String turnText, Optional<String> source, Optional<UUID> requestId) {
        return forTurn(turnText, turnText, source, requestId);
    }

    public ToolContext forTurn(String turnText, String original, Optional<String> source, Optional<UUID> requestId) {
        return new ToolContext(
                principal,
                conversationId,
                agentKey,
                depth,
                turnText,
                original,
                source,
                trail,
                requestId,
                deadline,
                images,
                device,
                taint,
                meter,
                continuation,
                photos);
    }

    /** 이번 턴의 사진. */
    public ToolContext withImages(List<URI> images) {
        return new ToolContext(
                principal,
                conversationId,
                agentKey,
                depth,
                turnText,
                original,
                source,
                trail,
                requestId,
                deadline,
                images,
                device,
                taint,
                meter,
                continuation,
                photos);
    }

    /** 이번 턴의 기기 문맥. */
    public ToolContext withDevice(Optional<TurnDevice> device) {
        return new ToolContext(
                principal,
                conversationId,
                agentKey,
                depth,
                turnText,
                original,
                source,
                trail,
                requestId,
                deadline,
                images,
                device,
                taint,
                meter,
                continuation,
                photos);
    }

    /** 이번 턴의 이어 찾기 기준. */
    public ToolContext withContinuation(TurnContinuation continuation) {
        return new ToolContext(
                principal,
                conversationId,
                agentKey,
                depth,
                turnText,
                original,
                source,
                trail,
                requestId,
                deadline,
                images,
                device,
                taint,
                meter,
                continuation,
                photos);
    }

    /** 이번 턴의 계량기 — 턴을 여는 쪽이 턴 id와 함께 만든다. */
    public ToolContext withMeter(TurnMeter meter) {
        return new ToolContext(
                principal,
                conversationId,
                agentKey,
                depth,
                turnText,
                original,
                source,
                trail,
                requestId,
                deadline,
                images,
                device,
                taint,
                meter,
                continuation,
                photos);
    }

    /** 더 이른 때로만 당긴다. */
    public ToolContext until(Instant until) {
        Instant earlier = deadline.filter(current -> current.isBefore(until)).orElse(until);
        return new ToolContext(
                principal,
                conversationId,
                agentKey,
                depth,
                turnText,
                original,
                source,
                trail,
                requestId,
                Optional.of(earlier),
                images,
                device,
                taint,
                meter,
                continuation,
                photos);
    }

    public ToolContext delegatedTo(String agentKey) {
        return new ToolContext(
                principal,
                conversationId,
                agentKey,
                depth + 1,
                turnText,
                original,
                source,
                trail,
                requestId,
                deadline,
                images,
                device,
                taint,
                meter,
                continuation,
                photos);
    }
}
