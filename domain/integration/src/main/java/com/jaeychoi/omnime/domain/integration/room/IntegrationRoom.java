package com.jaeychoi.omnime.domain.integration.room;

/**
 * 연동한 계정이 참여하고 있는 대화방 하나.
 *
 * <p>{@code externalId}는 제공자 안에서만 유일하다. 이름을 함께 들고 다니는 이유는 사용자가 고른 방을
 * 보여주려고 매번 제공자에게 목록을 묻지 않기 위해서다 — 제공자가 느리거나 토큰이 만료된 순간에도
 * "무엇을 골랐는지"는 보여줄 수 있어야 한다.
 */
public record IntegrationRoom(String externalId, String name) {}
