package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.TeamScheduleController.AnswerRequest;
import com.jaeychoi.omnime.app.api.controller.TeamScheduleController.ChangeCategoryTypeRequest;
import com.jaeychoi.omnime.app.api.controller.TeamScheduleController.ChangeParticipantsCanEditRequest;
import com.jaeychoi.omnime.app.api.controller.TeamScheduleController.CreateTeamScheduleRequest;
import com.jaeychoi.omnime.app.api.controller.TeamScheduleController.MyTeamRequestsResponse;
import com.jaeychoi.omnime.app.api.controller.TeamScheduleController.ReconfirmAnswerResponse;
import com.jaeychoi.omnime.app.api.controller.TeamScheduleController.ReconfirmRequest;
import com.jaeychoi.omnime.app.api.controller.TeamScheduleController.TeamPersonResponse;
import com.jaeychoi.omnime.app.api.controller.TeamScheduleController.TeamPlaceResponse;
import com.jaeychoi.omnime.app.api.controller.TeamScheduleController.TeamResponsesResponse;
import com.jaeychoi.omnime.app.api.controller.TeamScheduleController.TeamSchedulePageResponse;
import com.jaeychoi.omnime.app.api.controller.TeamScheduleController.TeamScheduleRowResponse;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamScheduleScope;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Team schedules", description = "모임 일정 — 만들기·목록·내가 답할 것·답하기·신청·관심 없음·받기·답 현황·성격 바꾸기·참여자 편집 바꾸기·기념일 다시 넣기")
public interface TeamScheduleApiSpec {

    @Operation(
            summary = "모임 일정 만들기",
            description = "멤버만. 일정 칸은 POST /v1/schedules와 같고(종류·색·외부 캘린더 짝 없음 — 색은 모임 색) categoryType(성격)이"
                    + " 필수다. audience=ALL(기본)이면 지금 멤버 중 나를 뺀 모두에게 참여 요청을 남기고 신청은 늘 받는다. SELECTED면"
                    + " targetUserIds에게만 남기고 applyOpen(기본 true)대로 신청을 받는다. ANNIVERSARY(기념일)는 요청·신청 없이 지금 멤버"
                    + " 모두를 참여자로 넣고, 뒤에 들어오는 멤버도 들어올 때 넣는다. ITINERARY는 하루 종일·반복 없음으로 접고, courseStops(POST"
                    + " /v1/schedules와 같은 모양·규칙)를 실으면 일정과 한 트랜잭션으로 코스를 저장한다. 모임이 끝나는"
                    + " 때보다 뒤에 시작하면 409. participantsCanEdit(참여자도 수정할 수 있어요)은 비우면 false다 — 만든 사람만 내용을"
                    + " 고치고 참여자는 완료·하위 작업 체크와 자기 알림만 한다(role CHECKER). lunar(음력 날)는 POST /v1/schedules와"
                    + " 같은 모양·규칙이다. 만든 일정의 모임 칸 한 줄을 돌려준다.")
    @ApiResponse(responseCode = "201", description = "만들었다")
    @ApiResponse(
            responseCode = "400",
            description = "칸이 틀림 · 성격 없음 (code TEAM_SCHEDULE_CATEGORY_TYPE_REQUIRED) · 고른 멤버 없음"
                    + " (TEAM_SCHEDULE_TARGETS_EMPTY) · 멤버이 아닌 사람 (TEAM_SCHEDULE_TARGET_NOT_MEMBER) · 나 자신"
                    + " (TEAM_SCHEDULE_TARGET_IS_CREATOR) · 음력 (LUNAR_CALENDAR_UNSUPPORTED · LUNAR_OUT_OF_RANGE ·"
                    + " LUNAR_DATE_MISMATCH)")
    @ApiResponse(responseCode = "402", description = "메모가 요금제 한도를 넘음 (code SCHEDULE_NOTES_LIMIT)")
    @ApiResponse(responseCode = "404", description = "멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND)")
    @ApiResponse(
            responseCode = "409",
            description = "모임이 끝나는 때 뒤에 시작 (code TEAM_SCHEDULE_AFTER_END, details[{teamEndsAt}])")
    @ApiResponse(responseCode = "410", description = "끝났거나 삭제 대기인 모임 (code TEAM_ENDED)")
    @ApiResponse(
            responseCode = "422",
            description = "여정이 아닌 성격에 코스를 실음 (code NOT_ITINERARY) · 코스가 기간 밖 (COURSE_STOP_OUT_OF_RANGE) · 코스가"
                    + " 너무 많음 (TOO_MANY_COURSE_STOPS) — 일정도 만들지 않는다")
    ResponseEntity<TeamScheduleRowResponse> create(Jwt accessToken, UUID teamId, CreateTeamScheduleRequest request);

    @Operation(
            summary = "모임 일정 목록",
            description = "모임 화면 일정 칸. 내가 볼 수 있는 것만(myPlace가 정하는 자리), 줄마다 myPlace·participantCount(만든 사람 포함)·"
                    + "(일정 주인에게) pendingApplicationCount. scope=UPCOMING(기본, 시작 이른 차례)·PAST(시작 늦은 차례). 반복 계열은"
                    + " 반복 끝으로 판정한다. cursor는 앞 페이지의 nextCursor, limit 1~50(기본 20). 끝난 모임도 볼 수 있다."
                    + " 내가 답하는 줄(myPlace INVITED·DECLINED·CAN_APPLY, 다시 묻기를 기다리는 PARTICIPANT)에는 conflicts{count,"
                    + " first{title,startAt,endAt,allDay}}(겹치는 내 일정, POST /v1/me/schedule-conflicts와 같은 규칙 — 다시 묻기는"
                    + " 바뀐 지금 시간, 회차 하나면 그 회차)가 실리고 다른 줄은 null이다. count 0은 확인했고 없다는 뜻이다."
                    + " dismissed는 내가 관심 없음으로 둔 줄이면 참이다(myPlace는 그대로 CAN_APPLY) — 앱이 \"참여할 수 있는 일정\"과"
                    + " \"관심 없는 일정\"을 가른다. participantPreview는 함께하는 사람 앞의 3명까지(일정 주인이 먼저, 그다음 들어온"
                    + " 차례) {userId, name, photoUrl} — 전체 수는 participantCount다. 페이지의 dismissedCount는"
                    + " 내가 관심 없음으로 둔 예정 일정(아직 끝나지 않았고 myPlace CAN_APPLY인 것) 수로, 페이지·scope와 상관없이 같다"
                    + " — 지난 일정은 세지 않는다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "limit·cursor가 틀림")
    @ApiResponse(responseCode = "404", description = "멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND)")
    TeamSchedulePageResponse list(Jwt accessToken, UUID teamId, TeamScheduleScope scope, String cursor, int limit);

    @Operation(
            summary = "내가 답할 것",
            description = "기다리는 참여 요청(INVITE)과 다시 묻기(RECONFIRM)를 모든 모임에서 모은다(진행 중이고 내가 멤버인 모임만). 일정이"
                    + " 이른 차례. count가 함께 탭·예정 탭 띠의 수다. 줄마다 conflicts{count, first{title,startAt,endAt,allDay}}"
                    + "(겹치는 내 일정, POST /v1/me/schedule-conflicts와 같은 규칙)가 실린다 — 참여 요청은 그 일정 전부(반복이면 앞으로"
                    + " 92일까지의 회차), 다시 묻기는 바뀐 지금 시간(회차 하나에 대한 것이면 그 회차). timePolls는 내가 아직 고르지 않은"
                    + " 모으는 중 시간 투표(진행 중이고 내가 멤버인 모임만, 마감이 이른 차례) {pollId, title, categoryType, unit, firstDay,"
                    + " lastDay, timezone, deadlineAt, askedAt, team{id,name,color}, creatorId, creatorName}다. count는 items와"
                    + " timePolls를 함께 센 수다. count 0은 확인했고 없다는 뜻이다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    MyTeamRequestsResponse myRequests(Jwt accessToken);

    @Operation(
            summary = "참여 요청에 답하기",
            description = "answer=JOIN(참여할게요 — 편집 자리로 캘린더에 들어간다)·DECLINE(못 가요). 못 간다고 했거나 답 없이 닫힌 요청에도"
                    + " JOIN할 수 있다(참여로 바꾸기). 같은 답을 다시 보내도 성공. 답한 뒤의 myPlace를 돌려준다.")
    @ApiResponse(responseCode = "200", description = "답했다")
    @ApiResponse(responseCode = "403", description = "끝난 모임의 일정 (code SCHEDULE_READ_ONLY)")
    @ApiResponse(responseCode = "404", description = "모임 일정이 아니거나 보이지 않음")
    @ApiResponse(responseCode = "409", description = "요청을 받은 자리가 아님 (code TEAM_SCHEDULE_ANSWER_NOT_ALLOWED)")
    TeamPlaceResponse answer(Jwt accessToken, UUID id, AnswerRequest request);

    @Operation(
            summary = "참여 신청",
            description = "myPlace가 CAN_APPLY일 때만. 거절된 신청은 다시 낼 수 없고, 취소했거나 나갔거나 닫힌 신청은 다시 낸다. 지난 일정에는"
                    + " 신청하지 못한다. 이미 신청했으면 그대로 성공.")
    @ApiResponse(responseCode = "200", description = "신청했다(myPlace=APPLIED)")
    @ApiResponse(responseCode = "403", description = "끝난 모임의 일정 (code SCHEDULE_READ_ONLY)")
    @ApiResponse(responseCode = "404", description = "모임 일정이 아니거나 보이지 않음")
    @ApiResponse(
            responseCode = "409",
            description =
                    "신청할 수 없음 — 거절된 적 있음·신청 안 받음·요청 받음·이미 참여·기념일·지난 일정 (code" + " TEAM_SCHEDULE_APPLY_NOT_ALLOWED)")
    TeamPlaceResponse apply(Jwt accessToken, UUID id);

    @Operation(summary = "참여 신청 취소", description = "기다리는 신청을 취소한다. 이미 취소했으면 그대로 성공. 취소한 뒤의 myPlace를 돌려준다.")
    @ApiResponse(responseCode = "200", description = "취소했다")
    @ApiResponse(responseCode = "404", description = "모임 일정이 아니거나 보이지 않음")
    @ApiResponse(responseCode = "409", description = "기다리는 신청이 없음 (code TEAM_SCHEDULE_APPLY_NOT_ALLOWED)")
    TeamPlaceResponse cancelApply(Jwt accessToken, UUID id);

    @Operation(
            summary = "관심 없음",
            description = "myPlace가 CAN_APPLY인 일정을 내 \"참여할 수 있는 일정\" 칸에서 빼 \"관심 없는 일정\"으로 모은다(목록의"
                    + " dismissed=true). 자리는 그대로 CAN_APPLY라 그대로 신청할 수 있고, 신청하면 풀린다. 모임을 떠나면 지워지고 일정"
                    + " 시간이 바뀌어도 그대로다. 만든 사람에게 알리지 않고 배지도 바뀌지 않는다. 이미 두었으면 그대로 성공.")
    @ApiResponse(responseCode = "204", description = "두었다")
    @ApiResponse(responseCode = "404", description = "모임 일정이 아니거나 보이지 않음")
    @ApiResponse(
            responseCode = "409",
            description =
                    "신청할 수 있는 자리가 아님 — 요청 받음·신청함·참여 중·거절됨·만든 사람·기념일 (code" + " TEAM_SCHEDULE_DISMISS_NOT_ALLOWED)")
    ResponseEntity<Void> dismiss(Jwt accessToken, UUID id);

    @Operation(summary = "관심 없음 풀기", description = "다시 보기·되돌리기. 내 관심 없음을 지운다. 두지 않았어도 204.")
    @ApiResponse(responseCode = "204", description = "풀었다")
    ResponseEntity<Void> undismiss(Jwt accessToken, UUID id);

    @Operation(summary = "기다리는 참여 신청", description = "일정 주인만. 신청한 차례로 [{userId, name, at(신청한 때)}].")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "403", description = "주인이 아님 (code SCHEDULE_OWNER_ONLY)")
    @ApiResponse(responseCode = "404", description = "모임 일정이 아니거나 보이지 않음")
    List<TeamPersonResponse> applications(Jwt accessToken, UUID id);

    @Operation(summary = "참여 신청 받기", description = "일정 주인만. 신청자가 편집 자리로 캘린더에 들어간다. 이미 받았으면 그대로 성공.")
    @ApiResponse(responseCode = "204", description = "받았다")
    @ApiResponse(responseCode = "403", description = "주인이 아님 (code SCHEDULE_OWNER_ONLY) · 끝난 모임 (SCHEDULE_READ_ONLY)")
    @ApiResponse(
            responseCode = "404",
            description = "모임 일정이 아니거나 보이지 않음 · 그 사람의 기다리는 신청이 없음 (code TEAM_SCHEDULE_APPLICATION_NOT_FOUND)")
    ResponseEntity<Void> acceptApplication(Jwt accessToken, UUID id, UUID userId);

    @Operation(summary = "참여 신청 거절", description = "일정 주인만. 거절된 사람은 다시 신청하지 못한다. 이미 거절했으면 그대로 성공.")
    @ApiResponse(responseCode = "204", description = "거절했다")
    @ApiResponse(responseCode = "403", description = "주인이 아님 (code SCHEDULE_OWNER_ONLY) · 끝난 모임 (SCHEDULE_READ_ONLY)")
    @ApiResponse(
            responseCode = "404",
            description = "모임 일정이 아니거나 보이지 않음 · 그 사람의 기다리는 신청이 없음 (code TEAM_SCHEDULE_APPLICATION_NOT_FOUND)")
    ResponseEntity<Void> declineApplication(Jwt accessToken, UUID id, UUID userId);

    @Operation(
            summary = "답 현황",
            description =
                    "일정 주인만(끝난 모임도). participants(함께하는 사람, 주인 제외)·pending(요청에 답 기다림)·declined(못 가요)·noResponse(일정이 시작할 때까지 답이 없어 닫힘).")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "403", description = "주인이 아님 (code SCHEDULE_OWNER_ONLY)")
    @ApiResponse(responseCode = "404", description = "모임 일정이 아니거나 보이지 않음")
    TeamResponsesResponse responses(Jwt accessToken, UUID id);

    @Operation(
            summary = "다시 묻기에 답하기",
            description = "날짜·시간이 바뀌어 다시 물은 것(team.reconfirm)에 답한다. occurrenceDate를 비우면 계열 전체, 있으면 그 회차의 것이다."
                    + " JOIN — 참여로 남는다. DECLINE — 계열이면 일정에서 빠지고(나가기와 같다. 남은 요청·신청·회차 다시 묻기는 취소되고 신청 받는"
                    + " 일정이면 다시 신청할 수 있다), 회차면 그 회차만 빠진다(그 회차는 나에게만 취소로 보이고 함께하는 챌린지의 그 회차 분모에서"
                    + " 빠진다). 답하지 않으면 그 시각이 지나 닫히고 참여로 남는다. 일정 주인에게는 다시 묻기가 없다.")
    @ApiResponse(responseCode = "200", description = "답했다 — 답한 뒤의 내 자리(빠져서 보이지 않게 됐으면 없음)와 남은 다시 묻기")
    @ApiResponse(responseCode = "403", description = "끝난 모임의 일정 (code SCHEDULE_READ_ONLY)")
    @ApiResponse(responseCode = "404", description = "모임 일정이 아니거나 보이지 않음")
    @ApiResponse(
            responseCode = "409",
            description = "기다리는 그 다시 묻기가 없음 — 이미 답함·닫힘·주인 (code TEAM_SCHEDULE_RECONFIRM_NOT_PENDING)")
    ReconfirmAnswerResponse reconfirm(Jwt accessToken, UUID id, ReconfirmRequest request);

    @Operation(
            summary = "기념일을 내 캘린더에 다시 넣기",
            description = "멤버 모두의 일정(ANNIVERSARY)을 스스로 뺀 멤버(myPlace=REMOVED)만. 편집 자리로 다시 들어간다. 이미 참여자면 그대로"
                    + " 성공. 뺀 사람은 모임에 다시 들어와도 저절로 넣지 않는다.")
    @ApiResponse(responseCode = "200", description = "넣었다(myPlace=PARTICIPANT)")
    @ApiResponse(responseCode = "403", description = "끝난 모임의 일정 (code SCHEDULE_READ_ONLY)")
    @ApiResponse(responseCode = "404", description = "모임 일정이 아니거나 보이지 않음")
    @ApiResponse(responseCode = "409", description = "기념일이 아니거나 뺀 자리가 아님 (code TEAM_SCHEDULE_REJOIN_NOT_ALLOWED)")
    TeamPlaceResponse rejoin(Jwt accessToken, UUID id);

    @Operation(
            summary = "모임 일정의 성격 바꾸기",
            description = "일정 주인만. 정리 규칙은 개인 종류의 성격 바꾸기와 같다 — 할 일에서 나가면 하위 작업을 메모로 옮기고, 반복을 새"
                    + " 성격에 맞추고(할 일·여정은 반복 없음, recurrence를 주면 챌린지는 그 반복), 여정이면 하루 종일로 접는다. 완료·체크"
                    + " 기록은 지우지 않는다(챌린지로 오가면 체크 방식만 바뀐다). 기념일과 다른 성격 사이는 409.")
    @ApiResponse(responseCode = "204", description = "바꿨다")
    @ApiResponse(responseCode = "403", description = "주인이 아님 (code SCHEDULE_OWNER_ONLY) · 끝난 모임 (SCHEDULE_READ_ONLY)")
    @ApiResponse(responseCode = "404", description = "모임 일정이 아니거나 보이지 않음")
    @ApiResponse(responseCode = "409", description = "기념일과 다른 성격 사이 (code TEAM_SCHEDULE_TYPE_CHANGE_NOT_ALLOWED)")
    ResponseEntity<Void> changeCategoryType(Jwt accessToken, UUID id, ChangeCategoryTypeRequest request);

    @Operation(
            summary = "모임 일정의 참여자 편집 바꾸기",
            description = "일정 주인만(만든 사람, 넘겨받았으면 넘겨받은 관리자). participantsCanEdit=true면 참여자(myPlace PARTICIPANT)도"
                    + " 내용(제목·시간·장소·메모·반복·코스·하위 작업 목록)을 고친다(role EDITOR). false면 참여자는 완료·하위 작업 체크와 자기"
                    + " 알림만 한다(role CHECKER — 내용을 고치면 403 SCHEDULE_CHECK_ONLY). 성격 바꾸기는 이 값과 상관없이 주인만이다. 일정"
                    + " 내용이 아니라 version은 오르지 않는다. 같은 값이면 아무 일도 없이 204.")
    @ApiResponse(responseCode = "204", description = "바꿨다")
    @ApiResponse(responseCode = "400", description = "participantsCanEdit가 없음")
    @ApiResponse(responseCode = "403", description = "주인이 아님 (code SCHEDULE_OWNER_ONLY) · 끝난 모임 (SCHEDULE_READ_ONLY)")
    @ApiResponse(responseCode = "404", description = "모임 일정이 아니거나 보이지 않음")
    ResponseEntity<Void> changeParticipantsCanEdit(Jwt accessToken, UUID id, ChangeParticipantsCanEditRequest request);
}
