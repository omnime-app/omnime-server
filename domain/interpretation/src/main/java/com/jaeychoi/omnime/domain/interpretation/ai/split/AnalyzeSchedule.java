package com.jaeychoi.omnime.domain.interpretation.ai.split;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleInterpretationService;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReader;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.NoScheduleFoundException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 일정 하나를 분석해 제안으로 남긴다(✦ AI 분석). 워커가 {@code ANALYZE} 잡마다 부른다.
 *
 * <p>읽는 것은 분석 지시문({@link ScheduleAnalysisReader})이고, 제안으로 만드는 것은 해석의 뒤쪽 그대로다
 * ({@link ScheduleInterpretationService#proposeAnalysis}) — 대상만 이 일정으로 못 박는다. 하위 작업 나누기처럼 따로 된 길을
 * 두지 않은 까닭은 새 일정·변경까지 내밀기 때문이다: 초안·종류 맞추기·겹침 찾기·반복 첫 회차 바로잡기를 두 벌 두면 한쪽만
 * 고쳐진다.
 *
 * <p><b>일정이 그사이 사라졌거나 고칠 자리를 잃었으면 모델을 부르지 않는다.</b> 빈손({@code NOTHING_TO_CHANGE})으로 끝난다.
 */
@Slf4j
@RequiredArgsConstructor
public class AnalyzeSchedule {

    private final AnalyzedScheduleLookup schedules;
    private final ScheduleAnalysisReader reader;
    private final ScheduleInterpretationService interpretation;
    private final UserTimezoneResolver timezones;

    /**
     * @param scheduleId 분석할 일정. 잡이 들고 온 것이다 — 일정이 지워지면 비어 있다
     * @param notes 요청할 때 읽은 메모. 비어 있을 수 있다
     * @param askedAt 분석을 누른 때
     * @throws NoScheduleFoundException 일정이 없거나 내밀 것이 없었다. 재시도하지 않는다
     */
    public List<ScheduleProposal> analyze(UUID userId, UUID scheduleId, String notes, Instant askedAt) {
        Optional<AnalyzedSchedule> schedule =
                scheduleId == null ? Optional.empty() : schedules.find(userId, scheduleId);
        if (schedule.isEmpty()) {
            log.info("analysis skipped: schedule {} is gone or no longer editable", scheduleId);
            throw new NoScheduleFoundException(InterpretationFailureReason.NOTHING_TO_CHANGE);
        }
        ScheduleReader.Reading reading =
                reader.read(userId, askedAt.atZone(timezones.timezoneOf(userId)), schedule.get(), notes);
        return interpretation.proposeAnalysis(userId, scheduleId, notes, reading);
    }
}
