package com.jaeychoi.omnime.domain.schedule.notes;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

import lombok.RequiredArgsConstructor;

/**
 * 일정 메모의 길이 규칙. <b>누가 보냈느냐에 따라 다르다.</b>
 *
 * <ul>
 *   <li>사용자가 적은 메모 — 소유자의 요금제 한도를 넘으면 402 {@code SCHEDULE_NOTES_LIMIT}다. 공유 일정도 소유자의 요금제로
 *       잰다(공유 한도와 같은 원칙)
 *   <li>캘린더 동기화로 들어온 메모 — 한도와 상관없이 받는다. 애플 캘린더의 긴 메모를 거절하면 그 일정의 동기화가 매번 같은
 *       자리에서 멈춘다. 저장 상한({@link #MAX_STORED_LENGTH})만 넘으면 자른다
 *   <li>AI에 넘길 메모 — 동기화로 들어와 한도보다 긴 메모도 여기서 막는다. 모델에게 가는 글의 길이는 요금제가 정한다
 * </ul>
 *
 * <p>글자 수는 Java {@link String#length()}(UTF-16 단위)로 센다. 전에 요청 본문을 막던 {@code @Size}와 같은 셈이다.
 */
@RequiredArgsConstructor
public class ScheduleNotes {

    /**
     * 저장하는 메모의 안전 상한. 요금제 한도와 별개다 — 동기화로 들어온 메모도 이보다 길면 앞에서부터 이만큼만 남긴다. 이보다 긴
     * 캘린더 메모는 사실상 없고, 있다면 대개 붙여 넣은 문서다.
     */
    public static final int MAX_STORED_LENGTH = 20_000;

    private final ScheduleNotesLimit limit;

    /**
     * 저장할 메모. 동기화면 저장 상한으로 자르고, 사용자가 적은 것이면 소유자의 요금제 한도로 막는다. {@code null}은
     * 그대로 {@code null}이다 — 수정에서는 "그대로 두기"라 잴 것이 없다.
     *
     * @throws PlanLimitExceededException 사용자가 적은 메모가 소유자의 요금제 한도를 넘는다(402)
     */
    public String accepted(UUID ownerId, String notes, boolean fromCalendarSync) {
        if (fromCalendarSync) {
            return capped(notes);
        }
        requireWithinPlan(ownerId, notes);
        return notes;
    }

    /**
     * 소유자의 요금제 한도 안인지. AI로 나누기처럼 메모를 모델에게 넘기기 전에도 부른다.
     *
     * @throws PlanLimitExceededException 메모가 소유자의 요금제 한도를 넘는다(402)
     */
    public void requireWithinPlan(UUID ownerId, String notes) {
        if (notes == null) {
            return;
        }
        int max = limit.maxNotesFor(ownerId);
        if (notes.length() > max) {
            throw new PlanLimitExceededException(PlanLimit.SCHEDULE_NOTES_LIMIT, "메모는 %d자까지 적을 수 있어요.".formatted(max));
        }
    }

    /**
     * AI에 넘길 메모 — <b>부른 사람</b>의 요금제 한도까지. 넘으면 막지 않고 앞에서부터 그만큼만 읽는다(AI 분석). 메모는 소유자의
     * 요금제로 적혔고 부른 사람은 함께 편집하는 사람일 수 있다 — 모델에게 가는 글의 값은 부른 사람이 낸다.
     *
     * <p>자르는 자리가 대리 쌍의 가운데면 그 앞에서 자른다. 그래서 읽은 길이가 한도보다 하나 짧을 수 있다.
     */
    public ReadNotes readableBy(UUID readerId, String notes) {
        if (notes == null || notes.isBlank()) {
            return new ReadNotes(null, null);
        }
        int max = limit.maxNotesFor(readerId);
        if (notes.length() <= max) {
            return new ReadNotes(notes, null);
        }
        int end = Character.isHighSurrogate(notes.charAt(max - 1)) ? max - 1 : max;
        return new ReadNotes(notes.substring(0, end), end);
    }

    /**
     * AI에 넘길 메모.
     *
     * @param text 읽을 글. 메모가 비어 있으면 비어 있다
     * @param readLength 잘랐으면 읽은 글자 수, 통째로 읽었으면 비어 있다 — 앱이 "메모가 길어 앞 500자만 읽었어요"를 띄운다
     */
    public record ReadNotes(String text, Integer readLength) {}

    /** 저장 상한으로 자른다. 자르는 자리가 이모지 같은 대리 쌍의 가운데면 그 앞에서 자른다 — 반쪽 글자를 남기지 않는다. */
    public static String capped(String notes) {
        if (notes == null || notes.length() <= MAX_STORED_LENGTH) {
            return notes;
        }
        int end = Character.isHighSurrogate(notes.charAt(MAX_STORED_LENGTH - 1))
                ? MAX_STORED_LENGTH - 1
                : MAX_STORED_LENGTH;
        return notes.substring(0, end);
    }
}
