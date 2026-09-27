package com.jaeychoi.omnime.domain.schedule.course;

import java.time.LocalDate;
import java.time.LocalTime;

/** 새로 적거나 통째로 고치는 코스 한 줄. id와 적은 때는 저장할 때 정해진다. */
public record CourseStopDraft(LocalDate day, LocalTime time, String title, String location, String memo) {}
