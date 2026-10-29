package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.interpretation.ai.WrittenNote;
import com.jaeychoi.omnime.domain.interpretation.job.DeviceContext;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.domain.interpretation.job.MessageMention;
import com.jaeychoi.omnime.domain.interpretation.job.RoomPost;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedText;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedTextConverter;
import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 해석 요청에 담긴 말 한 줄. {@code seq}가 보낸 차례다.
 *
 * <p><b>잡 엔티티에 컬렉션으로 매달지 않는다.</b> 말은 한 번 쓰면 바뀌지 않고 뒤에 붙기만 하는데, 잡은 상태가 바뀔 때마다 다시
 * 저장된다 — 컬렉션으로 들면 그때마다 말 목록을 다시 맞추느라 지우고 넣기를 되풀이하고, 그 순서에 따라 {@code (job_id, seq)}
 * 유니크에 걸린다. 따로 두고 어댑터가 새로 붙은 것만 넣는다. 목록은 잡 id 묶음 하나로 한 번에 읽는다.
 *
 * <p>{@code object_keys}는 객체 키의 JSON 배열이다. 배열의 원소로 질의할 일이 없어 별도 테이블도 JSONB도 쓰지 않는다. 고른
 * 모임·일정({@code mentions})과 기기 문맥({@code device})도 같다.
 */
@Entity
@Table(name = "interpretation_job_messages")
class InterpretationJobMessageEntity {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final TypeReference<List<String>> OBJECT_KEY_LIST = new TypeReference<>() {};
    private static final TypeReference<List<StoredMemo>> MEMO_LIST = new TypeReference<>() {};
    private static final TypeReference<List<StoredMention>> MENTION_LIST = new TypeReference<>() {};

    @Id
    private UUID id;

    @Column(name = "job_id", nullable = false)
    private UUID jobId;

    /** 잡에도 있지만 다시 둔다. 같은 말을 다시 보냈는지를 {@code (user_id, client_message_id)} 인덱스 하나로 본다. */
    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private int seq;

    @Convert(converter = SealedTextConverter.class)
    @Column(name = "text_enc")
    private SealedText textEnc;

    @Column(name = "object_keys")
    private String objectKeys;

    /**
     * 함께 보낸 메모. {@code [{"text":…,"writtenAt":"…Z"}]} JSON 배열을 칸째로 잠근다 — 메모 글은 보낸 글과 같은 사용자 글이다.
     * 메모 없이 보낸 말은 비어 있다.
     */
    @Convert(converter = SealedTextConverter.class)
    @Column(name = "memos_enc")
    private SealedText memosEnc;

    @Column(name = "sent_at", nullable = false)
    private OffsetDateTime sentAt;

    /** 앱이 이 말에 붙인 id. 앱이 만들지 않은 말에는 없다. */
    @Column(name = "client_message_id")
    private UUID clientMessageId;

    /** 메신저 방에 올라온 글이면 받아 둔 메시지. 한 메시지는 말 하나에만 담긴다(부분 유니크). */
    @Column(name = "source_message_id")
    private UUID sourceMessageId;

    /** 묶음 안에서 말한 사람의 가명(A, B, C …). 묶지 않는 글과 사용자가 보낸 말에는 없다. */
    @Column(name = "speaker")
    private String speaker;

    /** AI 대화 입력창에서 고른 모임·일정. id와 글 안의 자리뿐이라 잠그지 않는다. 고르지 않은 말은 비어 있다. */
    @Column(name = "mentions")
    private String mentions;

    /** 앱이 이 말과 함께 실은 기기 문맥(기기 설정 값). 잠그지 않는다. 싣지 않은 말은 비어 있다. */
    @Column(name = "device")
    private String device;

    protected InterpretationJobMessageEntity() {}

    private InterpretationJobMessageEntity(UUID jobId, UUID userId, int seq, InterpretationMessage message) {
        this.id = UuidV7.generate();
        this.jobId = jobId;
        this.userId = userId;
        this.seq = seq;
        this.textEnc = SealedText.of(message.text());
        this.objectKeys = writeObjectKeys(message.objectKeys());
        this.memosEnc = SealedText.of(writeMemos(message.memos()));
        this.sentAt = message.sentAt().atOffset(ZoneOffset.UTC);
        this.clientMessageId = message.clientMessageId();
        this.sourceMessageId = message.post() == null ? null : message.post().receivedMessageId();
        this.speaker = message.post() == null ? null : message.post().speaker();
        this.mentions = writeMentions(message.mentions());
        this.device = writeDevice(message.device());
    }

    static InterpretationJobMessageEntity of(UUID jobId, UUID userId, int seq, InterpretationMessage message) {
        return new InterpretationJobMessageEntity(jobId, userId, seq, message);
    }

    UUID jobId() {
        return jobId;
    }

    InterpretationMessage toDomain() {
        return new InterpretationMessage(
                clientMessageId,
                SealedText.textOf(textEnc),
                readObjectKeys(objectKeys),
                readMemos(SealedText.textOf(memosEnc)),
                sentAt.toInstant(),
                sourceMessageId == null ? null : new RoomPost(sourceMessageId, speaker),
                readMentions(mentions),
                readDevice(device));
    }

    private static String writeDevice(Optional<DeviceContext> device) {
        if (device.isEmpty()) {
            return null;
        }
        try {
            return OBJECT_MAPPER.writeValueAsString(new StoredDevice(device.get()
                    .settings()
                    .map(settings -> new StoredDeviceSettings(
                            settings.themeId(),
                            settings.textStep(),
                            settings.weekStart().name(),
                            settings.coloredWeekends().stream()
                                    .sorted()
                                    .map(DayOfWeek::name)
                                    .toList(),
                            settings.holidaysVisible(),
                            settings.timezoneFollowsDevice()))
                    .orElse(null)));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Interpretation message device context could not be serialized", e);
        }
    }

    private static Optional<DeviceContext> readDevice(String json) {
        if (json == null || json.isBlank()) {
            return Optional.empty();
        }
        try {
            StoredDevice stored = OBJECT_MAPPER.readValue(json, StoredDevice.class);
            StoredDeviceSettings settings = stored.settings();
            return Optional.of(DeviceContext.of(
                    settings == null
                            ? null
                            : new DeviceContext.Settings(
                                    settings.themeId(),
                                    settings.textStep(),
                                    DayOfWeek.valueOf(settings.weekStart()),
                                    settings.coloredWeekends() == null
                                            ? Set.of()
                                            : settings.coloredWeekends().stream()
                                                    .map(DayOfWeek::valueOf)
                                                    .collect(Collectors.toSet()),
                                    settings.holidaysVisible(),
                                    settings.timezoneFollowsDevice())));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Interpretation message device context could not be read", e);
        }
    }

    /** 기기 문맥. 몫마다 비어 있을 수 있다 — 화면 몫이 더해질 자리다. 모르는 칸은 읽지 않는다(새 몫을 쓴 판을 옛 서버가 읽어도 깨지지 않게). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    private record StoredDevice(StoredDeviceSettings settings) {}

    /** 기기의 화면 설정. 요일은 글자다(메모와 같다). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    private record StoredDeviceSettings(
            String themeId,
            int textStep,
            String weekStart,
            List<String> coloredWeekends,
            boolean holidaysVisible,
            boolean timezoneFollowsDevice) {}

    private static String writeMentions(List<MessageMention> mentions) {
        if (mentions.isEmpty()) {
            return null;
        }
        try {
            return OBJECT_MAPPER.writeValueAsString(mentions.stream()
                    .map(mention -> new StoredMention(
                            mention.kind().name(),
                            mention.id().toString(),
                            mention.occurrenceDate() == null
                                    ? null
                                    : mention.occurrenceDate().toString(),
                            mention.start(),
                            mention.length()))
                    .toList());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Interpretation message mentions could not be serialized", e);
        }
    }

    private static List<MessageMention> readMentions(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return OBJECT_MAPPER.readValue(json, MENTION_LIST).stream()
                    .map(mention -> new MessageMention(
                            MessageMention.Kind.valueOf(mention.kind()),
                            UUID.fromString(mention.id()),
                            mention.occurrenceDate() == null ? null : LocalDate.parse(mention.occurrenceDate()),
                            mention.start(),
                            mention.length()))
                    .toList();
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Interpretation message mentions could not be read", e);
        }
    }

    /** 이름표 하나. id·날짜는 글자다 — 매퍼에 시간 모듈을 달지 않으려고(메모와 같다). */
    private record StoredMention(String kind, String id, String occurrenceDate, int start, int length) {}

    private static String writeMemos(List<WrittenNote> memos) {
        if (memos.isEmpty()) {
            return null;
        }
        try {
            return OBJECT_MAPPER.writeValueAsString(memos.stream()
                    .map(memo -> new StoredMemo(memo.text(), memo.writtenAt().toString()))
                    .toList());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Interpretation message memos could not be serialized", e);
        }
    }

    private static List<WrittenNote> readMemos(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return OBJECT_MAPPER.readValue(json, MEMO_LIST).stream()
                    .map(memo -> new WrittenNote(memo.text(), Instant.parse(memo.writtenAt())))
                    .toList();
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Interpretation message memos could not be read", e);
        }
    }

    /** 잠근 칸 안의 메모 한 장. 쓴 시각은 ISO-8601 UTC 글자다 — 매퍼에 시간 모듈을 달지 않으려고. */
    private record StoredMemo(String text, String writtenAt) {}

    private static String writeObjectKeys(List<String> objectKeys) {
        if (objectKeys.isEmpty()) {
            return null;
        }
        try {
            return OBJECT_MAPPER.writeValueAsString(objectKeys);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Interpretation message object keys could not be serialized", e);
        }
    }

    private static List<String> readObjectKeys(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return OBJECT_MAPPER.readValue(json, OBJECT_KEY_LIST);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Interpretation message object keys could not be read", e);
        }
    }
}
