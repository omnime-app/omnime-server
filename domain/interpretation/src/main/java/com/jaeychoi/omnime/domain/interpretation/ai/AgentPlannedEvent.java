package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 에이전트의 제안 도구가 낸 일 하나 — 해석 결과와 같은 모양({@code action}·{@code schedule}·{@code changes}·…)의 JSON과, 서버가 이미 푼
 * 대상.
 *
 * <p>대상은 JSON에 실을 수 없다({@link ScheduleReference#scheduleId}는 JSON에서 읽지 않는다). 도구가 참조를 풀어 권한까지 확인한
 * id를 따로 넘긴다 — 모델이 쓴 글이 대상 id가 될 길이 없다.
 *
 * @param target 바꾸기·취소·하위 작업·코스의 대상. 생성에는 없다
 * @param occurrenceFrom 반복 일정의 어느 회차인지(그날 0시). 회차를 말하지 않았으면 없다
 * @param occurrenceTo 그 회차 날의 끝(다음 날 0시)
 * @param wholeSeries 반복 일정 전부를 가리키는가
 * @param photos 이 요청에 올린 사진 — 제안의 근거로 남는다. 부르는 쪽이 작업 행에서 푼 것이다(모델이 정하지 않는다). 없으면 비어 있다
 * @param alwaysAsk 자동화 설정과 확신에 상관없이 확인 카드로 남긴다 — 이 일을 낸 모델이 다른 사람이 쓴 글을 읽은 턴이었다(프롬프트 주입에 끌려갔을
 *     수 있다). 부르는 쪽이 서버의 턴 표시로 정한다(모델이 정하지 않는다)
 */
public record AgentPlannedEvent(
        JsonNode event,
        Optional<UUID> target,
        Optional<OffsetDateTime> occurrenceFrom,
        Optional<OffsetDateTime> occurrenceTo,
        boolean wholeSeries,
        List<InterpretationImage> photos,
        boolean alwaysAsk) {
    public AgentPlannedEvent {
        Objects.requireNonNull(event, "event");
        target = target == null ? Optional.empty() : target;
        occurrenceFrom = occurrenceFrom == null ? Optional.empty() : occurrenceFrom;
        occurrenceTo = occurrenceTo == null ? Optional.empty() : occurrenceTo;
        photos = photos == null ? List.of() : List.copyOf(photos);
    }

    public AgentPlannedEvent(
            JsonNode event,
            Optional<UUID> target,
            Optional<OffsetDateTime> occurrenceFrom,
            Optional<OffsetDateTime> occurrenceTo,
            boolean wholeSeries) {
        this(event, target, occurrenceFrom, occurrenceTo, wholeSeries, List.of(), false);
    }

    /** 같은 일, 이 사진들을 근거로. */
    public AgentPlannedEvent withPhotos(List<InterpretationImage> photos) {
        return new AgentPlannedEvent(event, target, occurrenceFrom, occurrenceTo, wholeSeries, photos, alwaysAsk);
    }

    /** 같은 일, {@code ask}면 언제나 확인 카드로. */
    public AgentPlannedEvent askingFirst(boolean ask) {
        return new AgentPlannedEvent(event, target, occurrenceFrom, occurrenceTo, wholeSeries, photos, ask);
    }

    public static AgentPlannedEvent creating(JsonNode event) {
        return new AgentPlannedEvent(event, Optional.empty(), Optional.empty(), Optional.empty(), false);
    }

    /** 바꿀 대상까지 정해 둔 일. 회차를 말했으면 그 날 하나, 아니면 계열 전부 여부만. */
    ScheduleReference referenceTo(UUID scheduleId) {
        return new ScheduleReference(
                ReferenceScope.ONE,
                null,
                occurrenceFrom.orElse(null),
                occurrenceTo.orElse(null),
                null,
                null,
                wholeSeries ? OccurrenceScope.ALL : OccurrenceScope.THIS,
                scheduleId);
    }
}
