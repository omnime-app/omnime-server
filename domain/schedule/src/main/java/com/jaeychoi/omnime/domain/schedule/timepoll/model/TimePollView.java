package com.jaeychoi.omnime.domain.schedule.timepoll.model;

import java.util.List;

import com.jaeychoi.omnime.domain.schedule.conflict.BusyInterval;
import com.jaeychoi.omnime.domain.schedule.team.TeamCard;

/**
 * 투표 상세 — 물어본 사람이 본다.
 *
 * @param creatorName 만든 사람의 닉네임. 익명화된 사람이면 비어 있다
 * @param me 내 답 상태
 * @param myCells 내가 칠한 칸, 이른 차례
 * @param answeredCount 고른 사람 수("없어요" 포함, 만든 사람 포함)
 * @param memberCount 물어본 사람 수(만든 사람 포함)
 * @param pending 아직 고르지 않은 사람. 만든 사람에게만 있고 다른 사람에게는 비어 있다({@code null})
 * @param cellCounts 칸별 가능한 사람. 만든 사람에게만 있고 다른 사람에게는 비어 있다({@code null})
 * @param myBusy 후보 기간 안 내 일정 구간(빗금). 남의 일정은 들지 않는다
 * @param targets 만들 때 고른 멤버(다시 묻기 폼을 채운다). 만든 사람에게만 있고 다른 사람에게는 비어 있다({@code null}). 멤버 모두에게
 *     물은 투표면 빈 목록이다. 참여를 신청해 들어온 사람과 지금 모임에 없는 사람은 들지 않는다
 * @param recommendations 추천 시간(많아야 3개, 설계 5절). 마감한(CLOSED) 투표의 만든 사람에게만 있고 그 밖에는 비어 있다({@code null})
 */
public record TimePollView(
        TimePoll poll,
        TeamCard team,
        String creatorName,
        TimePollMember me,
        List<TimePollCell> myCells,
        int answeredCount,
        int memberCount,
        List<TimePollPerson> pending,
        List<TimePollCellCount> cellCounts,
        List<TimePollPerson> targets,
        List<BusyInterval> myBusy,
        List<TimePollRecommendation> recommendations) {}
