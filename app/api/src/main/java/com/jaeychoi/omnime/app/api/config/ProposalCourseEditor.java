package com.jaeychoi.omnime.app.api.config;

import java.util.List;
import java.util.UUID;

import org.springframework.transaction.support.TransactionOperations;

import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCourseStop;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseEdit;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseEdits;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.ItineraryCourse;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.ItineraryCourses;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.CourseEditsNothingToApplyException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleTargetGoneException;
import com.jaeychoi.omnime.domain.schedule.course.CourseRevision;
import com.jaeychoi.omnime.domain.schedule.course.CourseStopDraft;
import com.jaeychoi.omnime.domain.schedule.course.CourseStopLimits;
import com.jaeychoi.omnime.domain.schedule.course.NotItineraryScheduleException;
import com.jaeychoi.omnime.domain.schedule.course.ReviseCourse;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.history.RecordScheduleEdit;
import com.jaeychoi.omnime.domain.schedule.sharing.EditSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;

import lombok.RequiredArgsConstructor;

/**
 * 수락된 코스 고치기를 여정에 반영한다({@link ProposalScheduleMutator#editCourse}). 더하기·바꾸기·빼기를 <b>한 트랜잭션에</b> 쓴다 —
 * 셋 중 하나라도 실패하면 코스는 수락 전 그대로이고, 제안은 대기로 돌아간다(수락 유스케이스가 되돌린다). 여러 줄을 따로 쓰면 "카페는
 * 옮겨졌는데 경포대는 안 들어간" 코스가 남는다.
 *
 * <p>곳은 <b>수락하는 순간의 코스에서</b> 다시 찾는다({@link CourseEdits#matchedAgainst}) — 맞춰 둔 줄은 id로, 여정을 고르기 전에 온
 * 줄은 이름으로. 그사이 지워진 곳은 건너뛰고, 반영할 것이 하나도 없으면 {@link CourseEditsNothingToApplyException}(409)이다.
 *
 * <p>이름·장소가 코스 한도보다 길면 <b>잘라서</b> 넣는다 — 새 여정 제안의 코스와 같다({@link ProposalScheduleCreator}). 기간 밖의 날도
 * 받는다({@link ReviseCourse}). 함께 편집하는 사람의 수락은 앱의 코스 고치기와 같은 길로 소유자의 여정을 고치고 마지막 수정을 적는다.
 */
@RequiredArgsConstructor
final class ProposalCourseEditor {

    private final ResolveScheduleAccess access;
    private final ItineraryCourses courses;
    private final ReviseCourse reviseCourse;
    private final EditSharedSchedule sharedEdits;
    private final CourseStopLimits limits;
    private final TransactionOperations transactions;
    /** 수정 기록 — 소유자의 수락도 함께 보는 여정이면 남긴다. 함께 편집하는 사람의 길은 {@link EditSharedSchedule}이 남긴다. */
    private final RecordScheduleEdit edits;

    /** 수정 기록을 모르는 조립. */
    ProposalCourseEditor(
            ResolveScheduleAccess access,
            ItineraryCourses courses,
            ReviseCourse reviseCourse,
            EditSharedSchedule sharedEdits,
            CourseStopLimits limits,
            TransactionOperations transactions) {
        this(access, courses, reviseCourse, sharedEdits, limits, transactions, RecordScheduleEdit.none());
    }

    UUID edit(ScheduleProposal proposal, UUID targetId) {
        try {
            ScheduleAccess granted = access.of(proposal.userId(), targetId);
            // 끝난 모임의 일정은 소유자에게도 보기만이다.
            granted.requireWritable();
            if (!granted.isOwner()) {
                granted.requireEdit();
            }
            ItineraryCourse course = courses.courseOf(proposal.userId(), targetId)
                    .orElseThrow(() -> new NotItineraryScheduleException(targetId));
            CourseEdits matched = proposal.courseEdits().matchedAgainst(course);
            if (matched.isEmpty()) {
                throw new CourseEditsNothingToApplyException(targetId);
            }
            CourseRevision revision = revisionOf(matched);
            transactions.executeWithoutResult(status -> {
                if (granted.isOwner()) {
                    edits.run(
                            proposal.userId(),
                            targetId,
                            granted.ownerId(),
                            () -> reviseCourse.revise(granted.ownerId(), targetId, revision));
                } else {
                    sharedEdits.edit(
                            proposal.userId(), targetId, ownerId -> reviseCourse.revise(ownerId, targetId, revision));
                }
            });
            return targetId;
        } catch (ScheduleNotFoundException e) {
            throw new ScheduleTargetGoneException(targetId, e);
        }
    }

    private CourseRevision revisionOf(CourseEdits edits) {
        List<CourseStopDraft> additions = edits.lines().stream()
                .filter(line -> line.kind() == CourseEdit.Kind.ADD)
                .map(line -> draftOf(line.after()))
                .toList();
        List<CourseRevision.Change> changes = edits.lines().stream()
                .filter(line -> line.kind() == CourseEdit.Kind.CHANGE)
                .map(line -> new CourseRevision.Change(line.stopId(), draftOf(line.after())))
                .toList();
        List<UUID> removals = edits.lines().stream()
                .filter(line -> line.kind() == CourseEdit.Kind.REMOVE)
                .map(CourseEdit::stopId)
                .toList();
        return new CourseRevision(additions, changes, removals);
    }

    private CourseStopDraft draftOf(DraftCourseStop stop) {
        return new CourseStopDraft(
                stop.day(),
                stop.time(),
                cut(stop.title(), limits.maxTitleLength()),
                cut(stop.location(), limits.maxLocationLength()),
                null);
    }

    private static String cut(String value, int max) {
        if (value == null || value.codePointCount(0, value.length()) <= max) {
            return value;
        }
        return value.substring(0, value.offsetByCodePoints(0, max)).strip();
    }
}
