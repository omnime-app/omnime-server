package com.jaeychoi.omnime.domain.team.integration;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** 모임 수명이 연동에 무엇을 알렸는지 차례대로 적는다. */
public final class RecordingTeamIntegrations implements TeamIntegrations {

    public final List<String> calls = new ArrayList<>();

    @Override
    public void ownerChanged(UUID teamId) {
        calls.add("ownerChanged:" + teamId);
    }

    @Override
    public void ended(UUID teamId) {
        calls.add("ended:" + teamId);
    }

    @Override
    public void restored(UUID teamId) {
        calls.add("restored:" + teamId);
    }

    @Override
    public void purged(UUID teamId) {
        calls.add("purged:" + teamId);
    }
}
