package com.jaeychoi.omnime.app.api.config.assistant;

import com.jaeychoi.omnime.domain.assistant.ref.EntityKind;

/** 이 서버의 도구가 다루는 종류. 종류마다 {@link AssistantVisibility}에 "누가 볼 수 있나"가 함께 있다. */
public final class AssistantKinds {
    public static final EntityKind SCHEDULE = new EntityKind("schedule", "s");
    public static final EntityKind TEAM = new EntityKind("team", "t");
    public static final EntityKind INVITE = new EntityKind("invite", "i");
    public static final EntityKind PROPOSAL = new EntityKind("proposal", "p");

    private AssistantKinds() {}
}
