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
    /** 내 메모장의 메모. 나만 본다. */
    public static final EntityKind MEMO = new EntityKind("memo", "m");
    /** 보관함에 붙잡아 둔 내 요청. 보기만 한다. */
    public static final EntityKind HELD = new EntityKind("held", "h");
    /** 모임의 일정 조율. 물어본 사람만 본다. */
    public static final EntityKind POLL = new EntityKind("poll", "v");
    /** 확인 카드(모임 만들기 등). 사람이 누르기 전에는 아무 일도 일어나지 않았다. */
    public static final EntityKind ACTION = new EntityKind("action", "a");

    private AssistantKinds() {}
}
