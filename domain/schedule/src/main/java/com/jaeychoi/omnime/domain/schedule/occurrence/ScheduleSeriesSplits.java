package com.jaeychoi.omnime.domain.schedule.occurrence;

import java.time.LocalDate;
import java.util.Optional;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;

/**
 * 계열 하나를 날짜 {@code from}에서 둘로 쪼개 쓰는 곳 — "이 일정부터 앞으로 전부". 계획은 {@link SplitScheduleSeries}가
 * 세우고, 이 포트는 그것을 <b>한 트랜잭션으로</b> 쓴다. 도메인 유스케이스는 트랜잭션을 모른다.
 */
public interface ScheduleSeriesSplits {

    /**
     * 순서대로: 옛 계열이 계획을 세울 때와 같은지 본다(아니면 낙관적 잠금 실패) → 새 계열을 만든다 → 원래 날짜가
     * {@code from}이거나 그 뒤인 회차 예외·완료 기록을 새 계열로 옮기고, 하위 작업 목록은 새 계열에 같은 제목·순서로 새로
     * 만든다 → 옛 계열을 끝낸다 → 새 계열의 규칙으로 옮겨 온 예외를 정리한다. 중간에 실패하면 아무것도 바뀌지 않는다.
     */
    Split apply(SeriesSplit plan);

    /**
     * @param before 계획을 세울 때 읽은 옛 계열
     * @param ended 끝을 {@code from} 전날로 당긴 옛 계열
     * @param next 새 계열(새 id). 첫 회차가 {@code from}이다
     * @param from 새 계열로 넘어가는 첫 원래 날짜
     */
    record SeriesSplit(Schedule before, Schedule ended, Schedule next, LocalDate from) {}

    /**
     * @param previous 끝을 당긴 옛 계열. 첫 회차에서 쪼개면 쪼개지 않으므로 비어 있다
     * @param next 새 계열(첫 회차에서 쪼갰으면 고친 그 계열)
     * @param unchanged {@code next}가 본문을 얹기 전 모습 — 무엇이 바뀌었는지 견줄 재료(모임 일정의 다시 묻기)
     * @param from {@code next}의 첫 원래 날짜
     */
    record Split(Optional<Schedule> previous, Schedule next, Schedule unchanged, LocalDate from) {

        /** 쓰는 곳(포트)이 돌려주는 모양 — 견줄 재료는 계획을 세운 쪽이 {@link #describing}으로 채운다. */
        public Split(Optional<Schedule> previous, Schedule next) {
            this(
                    previous,
                    next,
                    next,
                    next.startAt().atZoneSameInstant(next.timezone()).toLocalDate());
        }

        /** 견줄 재료를 채운 모양. */
        public Split describing(Schedule unchangedNext, LocalDate firstDate) {
            return new Split(previous, next, unchangedNext, firstDate);
        }
    }
}
