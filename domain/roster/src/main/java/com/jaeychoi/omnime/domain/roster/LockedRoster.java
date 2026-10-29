package com.jaeychoi.omnime.domain.roster;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** 잠근 근무표 하나. {@link Rosters#locked} 안에서만 쓴다. 쓰기마다 근무표의 {@code updated_at}을 {@code now}로 올린다. */
public interface LockedRoster {

    /** 잠근 뒤 다시 읽은 근무표 전체. */
    RosterSnapshot snapshot();

    /** 근무할 멤버를 넣거나 바꾼다. */
    void saveMember(RosterMember member, Instant now);

    /** 근무할 멤버를 빼고 그 사람의 다듬기 칸을 지운다. */
    void removeMember(UUID userId, int draftRevision, Instant now);

    /** 그날의 특정 날 인원을 통째로 바꾼다. 비면 그날은 근무 규칙 그대로다. */
    void replaceDayDemand(LocalDate date, List<DayDemand> entries, Instant now);

    /** {@code days}의 칸을 통째로 지우고 {@code cells}를 넣는다. {@code cells}는 모두 {@code days} 안에 있다. */
    void replaceDays(int revision, Collection<MemberDay> days, List<RosterAssignment> cells, Instant now);

    /** 있는 칸의 허용 표시를 바꾼다. 없는 칸은 건너뛴다. @return 바꾼 칸 수 */
    int setWaived(int revision, Collection<CellKey> cells, boolean waived, Instant now);

    void updateStatus(RosterStatus status, Instant now);

    /** 지움 표시. 그 뒤로 근무표는 어디에서도 보이지 않는다. */
    void softDelete(Instant now);
}
