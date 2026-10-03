package com.jaeychoi.omnime.domain.team;

import java.time.Instant;
import java.util.UUID;

/**
 * 모임을 만들거나 고칠 때 받는 칸 전부. 고치기도 칸 전체를 받는다 — 바꾸지 않은 칸은 지금 값을 그대로 담아 보낸다.
 *
 * <p>이름·설명은 앞뒤 공백을 떼고, 빈 설명은 설명 없음이다. 공개 여부와 들어오는 방식을 비우면 기본값(비공개·팀장이 받으면)이다.
 *
 * @param imageAssetId 대표 사진. 비어 있으면 사진 없음
 * @param color 모임 색. 캘린더의 모임 칩과 모임 일정 색이 된다
 * @param endsAt 끝나는 날. {@code endPolicy}와 함께 있거나 함께 없다
 * @throws InvalidTeamException 칸이 규칙에 맞지 않는다(400)
 */
public record TeamDraft(
        String name,
        String description,
        UUID imageAssetId,
        String color,
        TeamVisibility visibility,
        JoinPolicy joinPolicy,
        Instant endsAt,
        EndPolicy endPolicy) {

    /** 이름은 이만큼까지다. 목록 한 줄·캘린더 칩에 들어가는 길이다. */
    public static final int MAX_NAME_LENGTH = 20;

    /** 설명은 이만큼까지다. */
    public static final int MAX_DESCRIPTION_LENGTH = 100;

    /** 색 값의 길이. {@code #RRGGBB}나 색 이름이 들어간다. */
    public static final int MAX_COLOR_LENGTH = 16;

    public TeamDraft {
        name = name == null ? "" : name.strip();
        if (name.isEmpty()) {
            throw new InvalidTeamException(InvalidTeamException.Reason.NAME_BLANK);
        }
        if (name.codePointCount(0, name.length()) > MAX_NAME_LENGTH) {
            throw new InvalidTeamException(InvalidTeamException.Reason.NAME_TOO_LONG);
        }
        description = description == null || description.isBlank() ? null : description.strip();
        if (description != null && description.codePointCount(0, description.length()) > MAX_DESCRIPTION_LENGTH) {
            throw new InvalidTeamException(InvalidTeamException.Reason.DESCRIPTION_TOO_LONG);
        }
        if (color == null || color.isBlank() || color.strip().length() > MAX_COLOR_LENGTH) {
            throw new InvalidTeamException(InvalidTeamException.Reason.COLOR_INVALID);
        }
        color = color.strip();
        visibility = visibility == null ? TeamVisibility.PRIVATE : visibility;
        joinPolicy = joinPolicy == null ? JoinPolicy.APPROVAL : joinPolicy;
        if ((endsAt == null) != (endPolicy == null)) {
            throw new InvalidTeamException(InvalidTeamException.Reason.END_INCOMPLETE);
        }
    }

    /** @throws InvalidTeamException 끝나는 날이 지금이거나 이미 지났다(400) */
    public void requireEndsAfter(Instant now) {
        if (endsAt != null && !endsAt.isAfter(now)) {
            throw new InvalidTeamException(InvalidTeamException.Reason.ENDS_IN_PAST);
        }
    }
}
