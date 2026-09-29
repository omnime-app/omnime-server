package com.jaeychoi.omnime.app.api.config;

import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.job.EnqueueInterpretation;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.schedule.notes.ScheduleNotes;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulePermissionDeniedException;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewedSchedule;

import lombok.RequiredArgsConstructor;

/**
 * 일정 하나를 분석해 달라는 요청을 받는다(✦ AI 분석). 일정·메모 한도·해석 잡은 서로 모르는 도메인이라 엮는 일은
 * {@code app:api}의 몫이다.
 *
 * <ol>
 *   <li><b>고칠 수 있는 사람만</b> — 소유자이거나 함께 편집하는 사람. 볼 수 없으면 404, 보기·체크만 가능하면 403, 가져온
 *       일정(원본이 이긴다)이면 403 {@code SCHEDULE_READ_ONLY}. 결과가 고치자는 제안이라 고칠 수 없는 사람에게 만들어 줄 것이 없다
 *   <li><b>메모는 부른 사람이 보는 모습으로</b> 읽는다 — 그 사람에게 가린 메모는 모델에게도 가지 않는다. 비어 있어도 된다
 *   <li>메모가 <b>부른 사람</b>의 요금제 글자 수보다 길면 막지 않고 앞에서부터 그만큼만 읽는다. 읽은 길이를 돌려준다
 *   <li>잡으로 남긴다. 한도는 부른 사람 것이고, 같은 일정을 이미 분석하고 있으면 409 {@code ANALYSIS_IN_PROGRESS}(한도를 깎지
 *       않는다), 다 썼으면 붙잡아 둔다({@code HELD} — 부르는 쪽이 402를 낸다)
 * </ol>
 */
@RequiredArgsConstructor
public final class SubmitScheduleAnalysis {

    private final ViewSchedule viewSchedule;
    private final ScheduleNotes scheduleNotes;
    private final EnqueueInterpretation enqueueInterpretation;

    public Submitted submit(UUID userId, UUID scheduleId) {
        ViewedSchedule viewed = viewSchedule.view(userId, scheduleId);
        viewed.access().requireEdit();
        if (viewed.schedule().isReadOnly()) {
            throw new SchedulePermissionDeniedException(scheduleId, SchedulePermissionDeniedException.Reason.READ_ONLY);
        }
        ScheduleNotes.ReadNotes notes =
                scheduleNotes.readableBy(userId, viewed.schedule().description());
        InterpretationJob job = enqueueInterpretation.enqueueAnalysis(userId, scheduleId, notes.text());
        return new Submitted(job, notes.readLength());
    }

    /**
     * @param notesReadLength 메모가 길어 앞에서부터 읽은 글자 수. 통째로 읽었거나 메모가 없으면 비어 있다
     */
    public record Submitted(InterpretationJob job, Integer notesReadLength) {}
}
