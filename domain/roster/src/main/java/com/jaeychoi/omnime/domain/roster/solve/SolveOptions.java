package com.jaeychoi.omnime.domain.roster.solve;

/**
 * 계산 한 번의 선택.
 *
 * @param keepManual 직접 고친 칸 남기기(화면 5절 "처음부터 다시 짜기", 기본 켬) — 다듬기의 MANUAL 칸을 고정한다
 * @param allowShortCells 부족한 칸은 비워 두고 만들기(화면 4-1 ②) — 이번 계산에서만 부족한 칸의 필요 인원을 할 수 있는 사람 수로 낮춘다
 * @param relax WHAT_IF가 풀어 보는 조건. 다른 종류면 비어 있다
 * @param seedOffset "다른 대안 5개 더 보기"마다 하나씩 는다. 같은 입력·같은 값이면 같은 답이다
 * @param timeLimitSeconds 대안 하나당 시간 상한(초). 서버가 상한을 둔다("더 오래 찾아보기 최대 1분")
 */
public record SolveOptions(
        boolean keepManual, boolean allowShortCells, SolveRelax relax, int seedOffset, int timeLimitSeconds) {}
