package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.Arrays;
import java.util.Optional;

/**
 * Omni가 하지 않는 일과 그 일을 하는 앱 화면(2026-11-06 범위 줄이기, 문구는 사용자 확정 Q4). 앞문({@link JevTurnRouter})이 이 갈래라고 확신하면 모델을
 * 부르지 않고 이 한 줄로 답한다. 안내 지시문({@code prompts/agent/guide.txt})에도 같은 문장이 있다 — 확신이 낮아 안내가 받아도 같은 말이다.
 *
 * <p>일정 하나의 알림("치과 알림 꺼 줘")은 설정이 아니라 일정 바꾸기다. 앱 전체의 설정만 여기다.
 */
public enum OutsideOmni {
    /** 모임 자체의 관리 — 만들기·고치기·지우기·되살리기·나가기·내보내기·모임장 넘기기·초대 링크·가입 승인. */
    GROUP_ADMIN("모임 관리는 Omni가 하지 않아요. ‘함께’ 탭의 모임 화면에서 할 수 있어요."),
    /** 모임 근무표 — 짜기·근무 신청·교대·마감·게시·누가 근무하는지. 내 개인 근무는 일정 에이전트가 한다. */
    ROSTER("근무표는 Omni가 하지 않아요. 모임 화면의 ‘근무표’에서 할 수 있어요."),
    /** 내 일정 공유와 공유받은 일정 나가기. */
    SHARE("일정 공유는 Omni가 하지 않아요. 일정의 ‘공유’ 메뉴에서 할 수 있어요."),
    /** 입력창의 메모장. 일정 상세의 메모란은 일정 바꾸기다. */
    MEMO("메모장은 Omni가 다루지 않아요. 입력창의 ‘메모장’에서 쓸 수 있어요."),
    /** 앱 전체의 설정 — 알림 전체·자동 추가·시간대·이름·테마. */
    SETTINGS("설정은 Omni가 바꾸지 않아요. ‘설정’ 탭에서 바꿀 수 있어요.");

    private final String line;

    OutsideOmni(String line) {
        this.line = line;
    }

    /** 사람에게 보이는 한 줄. */
    public String line() {
        return line;
    }

    /** 앞문 판정의 보기 이름(agent-route.txt의 보기와 같다). */
    static Optional<OutsideOmni> ofChoice(String choice) {
        return Arrays.stream(values())
                .filter(kind -> kind.name().equals(choice))
                .findFirst();
    }
}
