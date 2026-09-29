package com.jaeychoi.omnime.domain.integration.message.bundle;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 한 방에서 방이 조용해질 때까지 관문을 통과한 메시지를 모은 것 — <b>한 번에 읽히는 단위</b>.
 *
 * <p>"9/3 ㄱ?" "ㄴㄴ 9/5 ㄱ" "ㅇㅋ"가 따로 읽히면 9/3과 9/5 제안이 둘 생긴다. 대화의 결론은 한 번에 읽어야 보인다. 그래서 방에 올라온
 * 말을 곧바로 나눠 주지 않고 묶음으로 모았다가, 방이 조용해지면(또는 너무 길어지면) 받는 사람마다 이 묶음 하나가 요청 하나가 된다.
 *
 * <p>{@code messages}는 <b>방에 올라온 차례</b>다. 통에 들어온 차례와 다를 수 있다 — 본문을 따로 불러야 하는 제공자는 먼저 쓴 말이
 * 늦게 도착한다. {@code context}는 묶음이 열리기 직전의 앞 말이다(관문에서 떨어진 것 포함, {@link RecentMessage}).
 *
 * <p>{@code openedAt}은 첫 말이 통에 들어온 때다. 최대 길이({@code max-age})를 그때부터 잰다.
 */
public record RoomBundle(
        UUID id, RoomBundleKey room, Instant openedAt, List<BundledMessage> messages, List<RecentMessage> context) {

    public RoomBundle {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(room, "room");
        if (messages == null || messages.isEmpty()) {
            throw new IllegalArgumentException("a room bundle holds at least one message");
        }
        messages = messages.stream()
                .sorted(Comparator.comparing(BundledMessage::occurredAt))
                .toList();
        context = context == null
                ? List.of()
                : context.stream()
                        .sorted(Comparator.comparing(RecentMessage::occurredAt))
                        .toList();
    }

    /**
     * 문맥을 규칙대로 추린 사본 — <b>첫 말보다 앞선</b> 말 가운데 {@code retention}보다 오래되지 않은 것의 마지막 {@code limit}개.
     *
     * <p>방마다 들고 있는 앞 말은 수명이 하루지만, 그 수명은 말이 더해질 때마다 다시 시작한다. 그래서 사흘 전 말이 들어 있을 수 있고,
     * 그런 말은 여기서 떨어진다. 묶음과 같은 때 들어온 말(첫 말과 시각이 같거나 늦은 것)은 묶음의 말이지 문맥이 아니다.
     */
    public RoomBundle withContextWithin(int limit, Duration retention) {
        Instant first = messages.getFirst().occurredAt();
        Instant oldest = first.minus(retention);
        List<RecentMessage> preceding = context.stream()
                .filter(recent -> recent.occurredAt().isBefore(first))
                .filter(recent -> !recent.occurredAt().isBefore(oldest))
                .toList();
        List<RecentMessage> kept = preceding.subList(Math.max(0, preceding.size() - limit), preceding.size());
        return new RoomBundle(id, room, openedAt, messages, kept);
    }

    /**
     * 이 묶음의 가명. <b>묶음의 말이 먼저</b>, 그다음 문맥의 말에서 처음 나온 사람 차례다 — 읽히는 말(묶음)의 첫 사람이 늘 A다.
     * 문맥에만 있는 사람은 그 뒤 글자를 받고, 묶음에도 있는 사람은 묶음에서 받은 글자 그대로다.
     */
    public SpeakerPseudonyms pseudonyms() {
        return SpeakerPseudonyms.inOrderOfAppearance(Stream.concat(
                        messages.stream().map(BundledMessage::speakerKey),
                        context.stream().map(RecentMessage::speakerKey))
                .toList());
    }

    /** AI에게 문맥으로 넘길 모양. 말한 사람은 이 묶음의 가명이다. */
    public List<BundleContextMessage> contextMessages() {
        SpeakerPseudonyms pseudonyms = pseudonyms();
        return context.stream()
                .map(recent -> new BundleContextMessage(
                        pseudonyms.of(recent.speakerKey()), recent.text(), recent.occurredAt()))
                .toList();
    }

    /** 이 묶음을 받을 수 있는 연동 전부. 말마다 받을 사람이 다를 수 있다(그사이 방을 고르거나 뺀 사람). 처음 나온 차례다. */
    public List<UUID> recipientConnectionIds() {
        return List.copyOf(messages.stream()
                .flatMap(message -> message.recipientConnectionIds().stream())
                .collect(Collectors.toCollection(LinkedHashSet::new)));
    }

    /** 이 연동이 묶음의 본문을 하나라도 직접 읽어 왔는지. 읽었다는 것이 곧 그 방을 볼 수 있다는 증명이다. */
    public boolean readBy(UUID connectionId) {
        return messages.stream().anyMatch(message -> connectionId.equals(message.fetchedByConnectionId()));
    }

    /** 이 연동이 받을 말. 방에 올라온 차례다. */
    public List<BundledMessage> messagesFor(UUID connectionId) {
        return messages.stream()
                .filter(message -> message.recipientConnectionIds().contains(connectionId))
                .toList();
    }
}
