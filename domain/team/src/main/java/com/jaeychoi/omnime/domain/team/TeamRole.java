package com.jaeychoi.omnime.domain.team;

/** 모임에서의 자리. 모임장은 늘 한 명이고 멤버 줄({@code team_members})의 이 값이 하나뿐인 출처다. */
public enum TeamRole {
    OWNER,
    MEMBER
}
