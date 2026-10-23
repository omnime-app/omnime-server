package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.interpretation.proposal.AskedTeamSettings;

/**
 * AI 대화에서 고른 모임에 만들 일정의 설정을 저장하는 모양({@code asked_team_settings_enc}). 도메인 레코드를 그대로 쓰지 않는 이유는
 * {@link StoredCourseEdits}와 같다 — 저장된 JSON이 코드보다 오래 산다. 못 맞춘 이름은 사용자가 말한 것이라 봉인한다.
 *
 * <p>못 읽는 값은 없는 것으로 읽는다 — 그 카드는 설정 없이 예전처럼 확인 시트를 연다. 한 칸 때문에 목록을 500으로 만들지 않는다.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
record StoredAskedTeamSettings(
        String type, Boolean everyone, List<UUID> members, List<String> unmatched, Boolean apply, Boolean editable) {

    private static final ObjectMapper JSON = new ObjectMapper();

    static String write(AskedTeamSettings settings) {
        if (settings == null) {
            return null;
        }
        try {
            return JSON.writeValueAsString(new StoredAskedTeamSettings(
                    settings.categoryType(),
                    settings.everyone(),
                    settings.memberIds().isEmpty() ? null : settings.memberIds(),
                    settings.unmatchedNames().isEmpty() ? null : settings.unmatchedNames(),
                    settings.applyOpen(),
                    settings.participantsCanEdit()));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("asked team settings could not be written", e);
        }
    }

    static AskedTeamSettings read(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            StoredAskedTeamSettings stored = JSON.readValue(json, StoredAskedTeamSettings.class);
            return new AskedTeamSettings(
                    stored.type(),
                    Boolean.TRUE.equals(stored.everyone()),
                    stored.members(),
                    stored.unmatched(),
                    Boolean.TRUE.equals(stored.apply()),
                    Boolean.TRUE.equals(stored.editable()));
        } catch (JsonProcessingException | IllegalArgumentException e) {
            return null;
        }
    }
}
