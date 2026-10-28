package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftSettings;

/**
 * 변경 제안이 함께 바꾸는 설정을 저장하는 모양({@code proposed_settings_enc}). 도메인 레코드를 그대로 쓰지 않는 이유는
 * {@link StoredCourseEdits}와 같다 — 저장된 JSON이 코드보다 오래 산다. 메모 글이 사용자가 말한 것이라 봉인한다.
 *
 * <p>못 읽는 값은 설정 없는 것으로 읽는다 — 그 카드는 시각·이름만 바꾸는 변경으로 남는다. 한 칸 때문에 목록을 500으로 만들지 않는다.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
record StoredDraftSettings(
        List<Integer> reminders,
        String notesAppend,
        String notesReplace,
        String color,
        String timezone,
        Boolean clearCategory,
        Boolean clearRepeatUntil,
        Integer anniversarySinceYear,
        List<Integer> milestoneDays,
        String teamKind,
        Boolean participantsCanEdit,
        List<String> drops) {

    private static final ObjectMapper JSON = new ObjectMapper();

    /** 바꾸는 설정도 사라지는 것도 없으면 칸을 비운다(개인 일정의 종류 바꾸기는 사라지는 것만 든다). */
    static String write(DraftSettings settings) {
        if (settings == null || (settings.isEmpty() && settings.drops().isEmpty())) {
            return null;
        }
        try {
            return JSON.writeValueAsString(new StoredDraftSettings(
                    settings.reminders(),
                    settings.notesAppend(),
                    settings.notesReplace(),
                    settings.color(),
                    settings.timezone(),
                    settings.clearCategory() ? true : null,
                    settings.clearRepeatUntil() ? true : null,
                    settings.anniversarySinceYear(),
                    settings.milestoneDays(),
                    settings.teamKind() == null ? null : settings.teamKind().name(),
                    settings.participantsCanEdit(),
                    settings.drops().isEmpty() ? null : settings.drops()));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("draft settings could not be written", e);
        }
    }

    static DraftSettings read(String json) {
        if (json == null || json.isBlank()) {
            return DraftSettings.none();
        }
        try {
            StoredDraftSettings stored = JSON.readValue(json, StoredDraftSettings.class);
            return new DraftSettings(
                    stored.reminders(),
                    stored.notesAppend(),
                    stored.notesReplace(),
                    stored.color(),
                    stored.timezone(),
                    Boolean.TRUE.equals(stored.clearCategory()),
                    Boolean.TRUE.equals(stored.clearRepeatUntil()),
                    stored.anniversarySinceYear(),
                    stored.milestoneDays(),
                    stored.teamKind() == null ? null : DraftCategoryKind.of(stored.teamKind()),
                    stored.participantsCanEdit(),
                    stored.drops());
        } catch (JsonProcessingException | IllegalArgumentException e) {
            return DraftSettings.none();
        }
    }
}
