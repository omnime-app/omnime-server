package com.jaeychoi.omnime.domain.roster.solve;

/**
 * 근무표 풀이기(설계 5절, S1). 규칙 계산이지 AI가 아니다 — 같은 입력이면 같은 답이고 호출 비용이 없다. 어댑터 하나가 제약 풀이기로
 * 모델을 만들고 시간 상한 안에서 푼다. 업체 이름은 어댑터에만 있다.
 *
 * <p>풀이기는 CPU를 다 쓰므로 부르는 쪽(워커)이 인스턴스당 동시 수를 정한다. 한 번의 호출은 스레드 하나다.
 */
public interface RosterSolver {

    /**
     * @throws SolverUnavailableException 풀이기를 불러오지 못했다(네이티브 라이브러리 누락·아키텍처 불일치)
     */
    SolverAnswer solve(SolverCall call);

    /** 기동 뒤 준비가 실패한 것으로 알려졌으면 거짓 — 계산 요청은 풀지 않고 바로 실패한다(설계 "준비 확인"). */
    boolean available();
}
