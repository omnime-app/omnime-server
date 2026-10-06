package com.jaeychoi.omnime.domain.schedule.team.respond;

import java.util.Optional;

import com.jaeychoi.omnime.domain.schedule.team.MyPlace;
import com.jaeychoi.omnime.domain.schedule.team.Reconfirm;

/**
 * 다시 묻기에 답한 뒤.
 *
 * @param place 답한 뒤의 자리. 계열에 못 간다고 해 빠졌고 이제 보이지 않는 일정이면 비어 있다
 * @param reconfirm 아직 기다리는 다시 묻기
 */
public record ReconfirmAnswered(Optional<MyPlace> place, Reconfirm reconfirm) {}
