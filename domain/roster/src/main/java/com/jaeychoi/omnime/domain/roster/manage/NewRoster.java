package com.jaeychoi.omnime.domain.roster.manage;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.DayDemand;
import com.jaeychoi.omnime.domain.roster.RosterMode;

/**
 * 근무표 만들기(1·2장)의 입력. 멤버·특정 날 인원은 만든 뒤에도 넣고 뺄 수 있어 비어 있어도 된다.
 *
 * @param timezone 근무표의 시간대(IANA). 신청 받기에는 반드시 — 마감을 첫날 0시와 견준다. 정하면 바꾸지 않는다(게시도 이것을 쓴다)
 * @param guests 임시 멤버(임시 멤버 서버 2) — 근무표 상한에 회원 멤버와 함께 든다
 * @param guestPairs 임시 멤버가 든 근무 짝 — 사람은 회원 번호 또는 같은 요청의 임시 멤버 이름
 */
public record NewRoster(
        String title,
        LocalDate startDate,
        LocalDate endDate,
        RosterMode mode,
        UUID templateId,
        Instant requestDeadline,
        List<MemberInput> members,
        List<DayDemand> dayDemands,
        String location,
        String notes,
        List<Integer> reminderMinutesBefore,
        String timezone,
        List<GuestInput> guests,
        List<GuestPairInput> guestPairs) {

    public NewRoster {
        members = List.copyOf(members == null ? List.of() : members);
        dayDemands = List.copyOf(dayDemands == null ? List.of() : dayDemands);
        guests = List.copyOf(guests == null ? List.of() : guests);
        guestPairs = List.copyOf(guestPairs == null ? List.of() : guestPairs);
    }

    /** 임시 멤버 없이. */
    public NewRoster(
            String title,
            LocalDate startDate,
            LocalDate endDate,
            RosterMode mode,
            UUID templateId,
            Instant requestDeadline,
            List<MemberInput> members,
            List<DayDemand> dayDemands,
            String location,
            String notes,
            List<Integer> reminderMinutesBefore,
            String timezone) {
        this(
                title,
                startDate,
                endDate,
                mode,
                templateId,
                requestDeadline,
                members,
                dayDemands,
                location,
                notes,
                reminderMinutesBefore,
                timezone,
                null,
                null);
    }

    /** 장소·메모·미리 알림 없이. */
    public NewRoster(
            String title,
            LocalDate startDate,
            LocalDate endDate,
            RosterMode mode,
            UUID templateId,
            Instant requestDeadline,
            List<MemberInput> members,
            List<DayDemand> dayDemands) {
        this(title, startDate, endDate, mode, templateId, requestDeadline, members, dayDemands, null, null, null, null);
    }
}
