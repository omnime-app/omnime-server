package com.jaeychoi.omnime.domain.support.investigate;

import java.util.Optional;

import com.jaeychoi.omnime.domain.support.ops.ButtonIds;

/** 서버 에러 알림을 조사하는 에이전트. 범위는 알림 버튼의 글자(요청 id·시각)로 서버가 정한다. 실패하면 비어 있다. */
public interface AlertInvestigator {

    Optional<SubmittedInvestigation> investigate(ButtonIds.AlertButton alert);
}
