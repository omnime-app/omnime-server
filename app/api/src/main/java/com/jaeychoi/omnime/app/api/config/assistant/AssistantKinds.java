package com.jaeychoi.omnime.app.api.config.assistant;

import com.jaeychoi.omnime.domain.assistant.ref.EntityKind;

/** 이 서버의 도구가 다루는 종류. 종류마다 {@link AssistantVisibility}에 "누가 볼 수 있나"가 함께 있다. */
public final class AssistantKinds {
    public static final EntityKind SCHEDULE = new EntityKind("schedule", "s");
    /** 내가 지운 내 일정. 되살리기 카드만 받는다 — 일정 도구는 지운 일정을 보지 못한다. */
    public static final EntityKind DELETED_SCHEDULE = new EntityKind("deleted_schedule", "d");

    public static final EntityKind TEAM = new EntityKind("team", "t");
    public static final EntityKind INVITE = new EntityKind("invite", "i");
    public static final EntityKind PROPOSAL = new EntityKind("proposal", "p");
    /** 보관함에 붙잡아 둔 내 요청. 보기만 한다. */
    public static final EntityKind HELD = new EntityKind("held", "h");
    /** 앞 턴에 보낸 내 사진 묶음(요청 하나). 나만 본다 — 메신저 방의 사진은 아니다. */
    public static final EntityKind PHOTOS = new EntityKind("photos", "ph");
    /** 모임의 일정 조율. 물어본 사람만 본다. */
    public static final EntityKind POLL = new EntityKind("poll", "v");
    /** 확인 카드(일정 조율 열기 등). 사람이 누르기 전에는 아무 일도 일어나지 않았다. */
    public static final EntityKind ACTION = new EntityKind("action", "a");
    /** 내 근무 종류(성격이 근무인 일정 종류). 나만 본다 — 근무 넣기·근무 시간대 카드가 가리킨다. */
    public static final EntityKind SHIFT_CATEGORY = new EntityKind("shift_category", "k");

    private AssistantKinds() {}
}
