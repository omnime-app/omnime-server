package com.jaeychoi.omnime.domain.schedule.sharing.link;

import java.util.List;

import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;

/**
 * 한 일정의 공유 화면.
 *
 * @param people 소유자가 맨 앞, 그다음 들어온 순
 * @param links 켜진 링크. 소유자에게만 있고 멤버에게는 비어 있다
 * @param allowance 한도. 소유자에게만 있다 — 앱은 요금제를 모르고 이 숫자로만 그린다
 */
public record ScheduleSharing(
        ScheduleAccess access, List<SharedMember> people, List<IssuedShareLink> links, SharingAllowance allowance) {}
