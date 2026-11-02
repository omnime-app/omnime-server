package com.jaeychoi.omnime.app.api.controller.spec;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.ScheduleController.AddCourseStopsRequest;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.CourseStopRequest;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.CourseStopResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.CreateScheduleRequest;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.CreateSchedulesRequest;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.CreateSchedulesResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.LookupSchedulesRequest;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.LookupSchedulesResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.OverdueScheduleResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.PairSchedulesRequest;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.PairSchedulesResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.ReplaceStepsRequest;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.ScheduleCursorPageResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.ScheduleOccurrenceResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.ScheduleResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.ScheduleStepResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.ScheduleSummaryResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.StepDoneRequest;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.UpdateScheduleRequest;
import com.jaeychoi.omnime.domain.schedule.model.SchedulePeriod;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Schedule", description = "확정 일정 생성·조회·수정·삭제")
public interface ScheduleApiSpec {

    @Operation(
            summary = "일정 생성",
            description =
                    """
                    확정 일정을 만든다.
                    recurrenceWeekdays는 매주 반복이 도는 요일이다(1=월 … 7=일).
                    **비워 두면 시작일의 요일**로 읽고, 매주가 아니면 저장하지 않는다.
                    외부 캘린더 짝(externalCalendarProvider·externalCalendarEventId 둘 다)을 실어 **새로 만들어지면**
                    그 일정은 외부 캘린더에서 가져온 사본으로 적히고 출처(source)는 CALENDAR다(GET /v1/calendar-sync/{providerKey}/pairs의
                    imported=true). 아이폰 캘린더는 양쪽으로 맞추므로 readOnly는 거짓이다. 짝을 풀어도 출처는 CALENDAR로 남는다.
                    같은 짝으로 이미 있는 일정이 있으면 새로 만들지 않고 그것을 돌려주며, 그때는 가져온 사본인지를 바꾸지 않는다.
                    수정(PATCH)으로 붙는 짝은 가져온 사본으로 적히지 않고, clearExternalCalendar=true로 짝을 비우면 함께 풀린다.

                    **메모(description) 글자 수는 소유자의 요금제로 막는다**(`/me/plan`의 `limits.maxNotesLength` — 무료 500·Plus 1,500,
                    Java 문자열 길이 즉 UTF-16 단위). 넘으면 402 `SCHEDULE_NOTES_LIMIT`다. 기기 캘린더 동기화가 보내는 요청은
                    `fromCalendarSync: true`를 싣는다 — 그때는 한도와 상관없이 받고, 20,000자를 넘는 부분만 잘라 저장한다.

                    **음력 일정**: `lunar`(`{"calendar":"KOREAN","month":9,"day":20,"leap":false}`)를 실으면 음력으로 고른 일정이다.
                    `startAt`은 첫 회차의 실제 양력 시각이고, 서버가 음력 달 자료(한국천문연구원, 앱과 같은 파일)로 `startAt`의 날(일정
                    시간대)이 정확히 그 음력 날인지 다시 셈한다. 매월·매년 반복이면 회차가 음력을 따라 돈다 — 매년은 해마다 같은 음력 달·날
                    (윤달로 골랐으면 그해에 윤달이 없을 때 평달), 매월은 윤달을 포함한 음력 달마다 같은 날, 그 달에 없는 30일은 그 달의
                    마지막 날, 자료 범위(음력 1900~2049년) 밖의 해에는 회차가 없다. 매일·매주·반복 없음은 양력 그대로다. 비우면 양력이다.
                    """)
    @ApiResponse(responseCode = "201", description = "생성 성공")
    @ApiResponse(
            responseCode = "400",
            description =
                    "SHIFT_TYPE_REQUIRED — categoryId가 근무 종류임. 근무 일정은 POST /v1/categories/{id}/shift-schedules로 만든다"
                            + " · LUNAR_CALENDAR_UNSUPPORTED(lunar.calendar가 KOREAN이 아님) · LUNAR_OUT_OF_RANGE(시작 날이 음력 자료"
                            + " 범위 밖) · LUNAR_DATE_MISMATCH(시작 날이 그 음력 날이 아님)")
    @ApiResponse(responseCode = "402", description = "메모가 요금제 한도를 넘음 (code SCHEDULE_NOTES_LIMIT)")
    ResponseEntity<ScheduleResponse> create(Jwt accessToken, CreateScheduleRequest request);

    @Operation(
            summary = "일정 여러 개 생성",
            description =
                    """
                    기기 캘린더 동기화가 일정을 묶음으로 만든다. schedules는 한 건 생성(POST /v1/schedules)의 본문과 같은 모양이고
                    **최대 200개**다(넘으면 400). 형식·메모·카테고리가 틀린 항목은 저장 전에 그 항목만 거절하고,
                    **남은 것은 한 번에 저장한다** — 하나가 거절돼도 나머지는 만든다.
                    results는 보낸 순서대로이고, 만들었으면 schedule이, 거절됐으면 rejection(영문 사유)이 찬다.
                    같은 외부 캘린더 짝으로 이미 있는 일정은 새로 만들지 않고 그것을 돌려준다 — 응답을 못 받고 다시 보내도 두 벌이 되지
                    않는다. 한 묶음에 같은 짝이 두 번 오면 둘 다 같은 일정을 받는다. 저장하는 사이 다른 기기가 같은 짝을 먼저 만들면
                    이 요청은 아무것도 저장하지 않고 409로 끝난다 — 다시 보내면 이미 있는 일정으로 잡힌다. 메모 규칙은 한 건 생성과
                    같다(fromCalendarSync). 근무 종류(categoryId)의 항목은 근무 시간대를 실을 수 없어 그 항목만 거절한다
                    (한 건 생성의 400 SHIFT_TYPE_REQUIRED와 같은 규칙).
                    """)
    @ApiResponse(responseCode = "200", description = "처리함(항목별 결과는 results)")
    CreateSchedulesResponse createAll(Jwt accessToken, CreateSchedulesRequest request);

    @Operation(
            summary = "일정 여러 개 상세 조회",
            description =
                    "ids(최대 200)의 상세를 메모까지 담아 돌려준다. 상세(GET /v1/schedules/{id})와 같은 모양이다. 없거나 볼 수 없는 id는 빠진다. 아무것도 바꾸지 않는다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    LookupSchedulesResponse lookup(Jwt accessToken, LookupSchedulesRequest request);

    @Operation(
            summary = "외부 캘린더 짝 여러 개 적기",
            description =
                    "pairs(최대 200)의 일정마다 외부 캘린더 짝을 적는다. 한 건 수정(PATCH)으로 짝만 적는 것과 같다 — 읽기 전용 일정도 받고, 가져온 사본으로 적히지 않는다. 내 개인 일정은 한 번에 적고 모임·함께하는 일정은 하나씩 적는다. 다른 일정이 이미 가진 짝은 그 항목만 거절한다. results는 보낸 순서대로이고 거절된 것만 rejection이 찬다.")
    @ApiResponse(responseCode = "200", description = "처리함(항목별 결과는 results)")
    PairSchedulesResponse pairAll(Jwt accessToken, PairSchedulesRequest request);

    @Operation(summary = "일정 커서 페이지 조회", description = "정렬은 startAt ASC, id ASC로 고정이다. cursor가 있으면 from은 무시한다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    ScheduleCursorPageResponse list(Jwt accessToken, OffsetDateTime from, String cursor, int limit);

    @Operation(
            summary = "기간 내 일정 조회",
            description =
                    "월간 캘린더 그리드용. from~to 기간과 겹치는 일정을 페이지 메타 없이 전부 반환한다. 둘 다 필수다. 반복 일정은 계열이 아직 끝나지 않았으면 첫 회차가 기간보다 앞서도 포함하며, 회차로 펼치지 않고 계열 행을 한 번만 돌려준다 — 그 기간에 실제 회차가 없는 계열(월요일에만 도는 회의를 수요일 하루로 물은 경우)도 들어 있다. \"이 기간에 실제로 무엇이 있나\"에 답하려면 GET /v1/schedules/occurrences를 쓴다. 반복 계열 항목에는 occurrenceOverrides(회차 예외 전부 — 지움·옮김·이 회차만 이름/장소, 원래 날짜 순)가 기간과 상관없이 실린다. 반복이 아니거나 예외가 없으면 빈 배열이다. 옮긴 회차가 기간과 겹치는 계열은 계열 자체가 기간 밖이어도 든다. completedDates에는 기간 안으로 옮겨 온 회차의 원래 날짜 기록도 든다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "to가 from보다 앞서거나 기간이 허용 범위를 초과함")
    List<ScheduleSummaryResponse> range(Jwt accessToken, OffsetDateTime from, OffsetDateTime to);

    @Operation(
            summary = "기간 안의 회차 조회",
            description =
                    "from~to 기간 [from, to)에 실제로 있는 회차를 회차마다 한 줄씩, 회차 시작 순으로 돌려준다. 둘 다 필수이고 기간(to − from)은 고정 길이 92×24시간(2,208시간)까지다 — 달력 날이 아니라 순간의 차이로 재므로, 서머타임이 끝나는 날을 낀 92일치 자정~자정은 1시간 넘쳐 400이 될 수 있다(to = from + 2,208시간은 받는다). 반복 계열은 그 기간에 회차가 있을 때만 들고, 회차가 여럿이면 여러 줄이다. 여러 날에 걸친 회차는 기간과 겹치면 든다(기간보다 먼저 시작했어도). 며칠째 기념일은 그 회차의 날마다 든다. 날은 사용자 프로필의 시간대에서 세며 규칙은 앱 달력과 같다. 각 줄은 /range의 항목과 같은 칸(계열의 startAt·endAt 그대로)에 occurrenceStartAt·occurrenceEndAt(이 회차의 시작·끝, 계열과 같은 길이)과 occurrenceDate(회차가 시작하는 날, 사용자 시간대)를 더한다. 회차 예외를 따른다 — 지운 회차는 줄이 없고, 옮긴 회차는 새 시각이다(원래 날짜가 기간 밖이어도 든다). originalDate는 이 회차의 원래 날짜로 완료 기록·하위 작업 체크·'이 회차만' 편집의 키다. occurrenceTitle·occurrenceLocation·occurrenceAllDay는 이 회차의 이름·장소·종일(이 회차만 바꾼 값이 없으면 계열의 것), overridden은 이 회차에 예외가 있는지다. 계열의 occurrenceOverrides(회차 예외 전부)는 계열마다 이 응답의 첫 줄에만 싣고, 같은 계열의 다음 줄은 null이다 — null은 앞 줄의 것을 쓰라는 뜻이고 빈 배열(예외 없음)과 다르다. 계열 id(id)로 모아 쓴다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "to가 from보다 앞서거나 같음, 또는 to − from이 92×24시간을 넘음")
    List<ScheduleOccurrenceResponse> occurrences(Jwt accessToken, OffsetDateTime from, OffsetDateTime to);

    @Operation(
            summary = "일정 검색",
            description =
                    "제목·장소·설명 부분 일치(q), 카테고리(categoryId), 기간(period)을 AND로 묶어 검색한다. q는 대소문자를 가리지 않고 %·_ 도 그냥 문자로 다룬다. period는 ALL(기본)·UPCOMING·PAST이고, UPCOMING은 startAt 오름차순, ALL·PAST는 내림차순으로 정렬한다. 세 조건이 모두 비어 있으면 사용자의 일정 전체를 페이지로 돌려준다. 반복 일정은 계열이 끝났는지로 기간을 판정하며, 회차로 펼치지 않고 계열 행을 한 번만 돌려준다. 페이징은 GET /v1/schedules와 같은 커서 방식이고, 조건을 바꾸면 커서 없이 다시 시작한다. totalElements는 조건에 맞는 전체 개수로 첫 페이지(cursor 없음)에서만 채워지고 limit과 무관하다 — 이후 페이지와 GET /v1/schedules에서는 null이다. shared=true는 앱의 \"공유\" 종류로, 공유받은 일정만 찾는다(공유받은 일정에는 내 종류가 없어 categoryId와 함께 주면 비어 있다).")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "limit이 허용 범위를 벗어났거나 cursor·period 형식이 잘못됨")
    ScheduleCursorPageResponse search(
            Jwt accessToken,
            String q,
            UUID categoryId,
            SchedulePeriod period,
            boolean shared,
            String cursor,
            int limit);

    @Operation(
            summary = "일정 상세 조회",
            description = "일정 하나를 id로 조회한다. 반복 계열이면 occurrenceOverrides(회차 예외 전부)가 목록(/range)과 같은 모양으로 실린다."
                    + " 반복 계열의 steps[].done은 회차마다다 — occurrenceDate(회차의 원래 날짜)를 주면 그 회차, 없으면 '지금 회차'"
                    + "(사용자 시간대 오늘을 포함해 그 뒤로 시작하는 첫 회차, 지운 회차는 건너뜀)의 체크다."
                    + " 함께 보는 일정이면 sharing(내 자리·함께하는 사람 수·소유자 닉네임)과 lastEdit(함께 보는 값의 마지막 수정)이"
                    + " 실린다. 함께하는 사람에게 categoryId·reminderMinutesBeforeList는 그 사람의 것이고, 외부 캘린더 짝과 근거는 비어 있다."
                    + " 근무의 연장(개인 근무 shift.overtime · 모임 근무 team.shift.overtime)은 보는 사람 자신이 남긴 것만 실린다"
                    + " — 함께하는 사람·모임장·다른 멤버에게는 빠진다. 목록(/range·/occurrences·검색)도 같다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 일정이거나 존재하지 않음")
    ScheduleResponse detail(Jwt accessToken, UUID id, LocalDate occurrenceDate);

    @Operation(
            summary = "일정 수정",
            description = "준 필드만 바꾼다. readOnly 일정(외부 캘린더에서 가져온 것)은 외부 캘린더 짝(externalCalendar*)만"
                    + " 바꿀 수 있고, 그 밖의 칸을 주면 409다. 회차를 정하는 칸(시각·길이·종일·시간대·주기·요일·끝·처음 해)이"
                    + " 바뀌면 회차 예외를 정리한다 — 키 날짜가 새 규칙의 회차가 아닌 예외는 지우고, 반복을 끄면 전부 지운다."
                    + " 같은 값을 다시 보내면(옛 앱) 예외는 그대로다. 응답의 occurrenceOverrides는 정리한 뒤의 것이다."
                    + " 함께하는 사람의 categoryId·reminderMinutesBeforeList는 그 사람의 것으로 적고(보기만 가능해도 된다),"
                    + " 나머지 칸은 소유자의 일정에 적는다(편집 가능이어야 한다)."
                    + " 메모 길이 규칙은 생성과 같다 — 공유 일정도 소유자의 요금제로 재고, fromCalendarSync=true면 한도 없이 받는다."
                    + " description을 싣지 않으면(null) 메모는 그대로이고 길이를 재지 않는다."
                    + " 개인 근무: 시각만 바꾸면 시간대·약칭·이름·색은 그대로이고 근무 날만 새 시작으로 다시 센다. shiftTypeId를 실으면"
                    + " 시간대를 바꾸고 약칭·이름·색을 다시 복사하며, 함께 보낸 시각이 지금과 같으면 새 시간대의 시각으로 채운다."
                    + " 근무 종류의 일정에는 반복을 붙일 수 없다. fromCalendarSync=true인 제목 끝의 \" · {약칭}\"은 떼고 적는다."
                    + " 음력(lunar): 실으면 새 시작 날(일정 시간대)과 정확히 맞아야 한다(규칙·코드는 생성과 같다). startAt을 함께 보내며"
                    + " lunar를 비우면(null) 양력으로 바꾼다(음력 줄을 지운다). startAt 없이 비운 수정과 fromCalendarSync=true인 수정은"
                    + " 음력을 그대로 둔다 — 그때 시작 날이 옮겨지면 새 날의 음력 날을 따른다.")
    @ApiResponse(
            responseCode = "400",
            description =
                    "SHIFT_NO_RECURRENCE(근무 종류에 반복) · SHIFT_TYPE_NOT_FOUND(그 종류의 시간대가 아님) · SHIFT_TYPE_REQUIRED(고친 결과가"
                            + " 근무 종류인데 개인 근무(shift)가 없음 — 다른 종류에서 근무 종류로 옮기려면 shiftTypeId를 함께 보낸다)"
                            + " · LUNAR_CALENDAR_UNSUPPORTED · LUNAR_OUT_OF_RANGE · LUNAR_DATE_MISMATCH(생성과 같다)")
    @ApiResponse(responseCode = "409", description = "SHIFT_ALREADY_EXISTS — 그날 같은 시간대 근무가 이미 있음")
    @ApiResponse(responseCode = "200", description = "수정 성공")
    @ApiResponse(responseCode = "402", description = "메모가 소유자의 요금제 한도를 넘음 (code SCHEDULE_NOTES_LIMIT)")
    @ApiResponse(responseCode = "403", description = "보기만 가능한데 함께 보는 값을 바꾸려 함 (code SCHEDULE_VIEW_ONLY)")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 일정이거나 존재하지 않음")
    @ApiResponse(responseCode = "403", description = "readOnly 일정·근무표의 근무라 고칠 수 없음 (code SCHEDULE_READ_ONLY)")
    ScheduleResponse update(Jwt accessToken, UUID id, UpdateScheduleRequest request);

    @Operation(
            summary = "일정 삭제",
            description = "일정을 지운다. readOnly 일정은 지울 수 없다 — 원본에서 지우면 다음 동기화가 따라온다."
                    + " 함께 보는 일정은 소유자가 지우면 모두에게서 사라지고, 함께하는 사람이 부르면 나가기다(그 사람 달력에서만 사라진다).")
    @ApiResponse(responseCode = "204", description = "삭제 성공")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 일정이거나 존재하지 않음")
    @ApiResponse(responseCode = "403", description = "readOnly 일정·근무표의 근무라 지울 수 없음 (code SCHEDULE_READ_ONLY)")
    ResponseEntity<Void> delete(Jwt accessToken, UUID id);

    @Operation(summary = "함께 보는 일정에서 나가기", description = "내 달력에서만 사라지고 다른 사람에게는 그대로 남는다.")
    @ApiResponse(responseCode = "204", description = "나갔다")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 일정이거나 존재하지 않음")
    @ApiResponse(responseCode = "409", description = "소유자는 나갈 수 없음 (code SCHEDULE_OWNER_CANNOT_LEAVE)")
    ResponseEntity<Void> leave(Jwt accessToken, UUID id);

    @Operation(
            summary = "회차 완료 체크",
            description =
                    """
                    그 날짜의 회차를 해냈다고 적는다. 하위 작업이 있으면 함께 체크한다 — 반복 일정은 그 회차의 체크만. **이미 적혀 있어도 204다** — 체크는 두 번 닿기 쉬운 자리라
                    두 번째를 실패로 만들지 않는다. 날짜는 앱이 정한다(사용자 시간대의 '그날'이다).
                    반복하지 않는 일정도 같은 길을 쓴다 — 회차가 하나뿐인 것으로 본다.
                    키는 회차의 **원래 날짜**다. 옮긴 회차를 옮긴 날짜로 보내면(옛 앱) 그 날짜가 규칙의 회차가 아니고 그날로
                    옮겨 온 회차가 하나뿐일 때 원래 날짜로 맞춰 적는다. 되돌리기도 같은 규칙이다.
                    """)
    @ApiResponse(responseCode = "204", description = "적었거나, 이미 적혀 있었다")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 일정이거나 존재하지 않음")
    ResponseEntity<Void> complete(Jwt accessToken, UUID id, LocalDate date);

    @Operation(summary = "회차 완료 되돌리기", description = "체크를 지운다. **없던 것을 지워도 204다.**")
    @ApiResponse(responseCode = "204", description = "지웠거나, 없었다")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 일정이거나 존재하지 않음")
    ResponseEntity<Void> uncomplete(Jwt accessToken, UUID id, LocalDate date);

    @Operation(
            summary = "단계 목록 바꾸기",
            description =
                    """
                    단계 목록을 **통째로** 바꾼다. 순서 바꾸기·지우기·더하기가 한 번에 일어나는 화면이라
                    낱개 연산으로 나누지 않는다. **순서는 보낸 차례다** — sortOrder를 받지 않는다.
                    빈 배열을 보내면 단계를 모두 지운다.

                    **한도: 개수는 요금제(`/me/plan`의 `limits.maxStepsPerSchedule`), 제목은 40자.** 늘리는 쪽만 막는다 — 이미 더
                    많이 가진 목록은 줄이거나 그대로 다시 보내도 통과하고, 이미 있던 긴 제목은 그대로 두면 통과한다.
                    """)
    @ApiResponse(responseCode = "200", description = "바뀐 목록")
    @ApiResponse(responseCode = "400", description = "제목이 비었거나, 새로 쓴 제목이 40자를 넘음")
    @ApiResponse(responseCode = "422", description = "요금제 한도를 넘게 늘리려 함 — `code: TOO_MANY_SCHEDULE_STEPS`")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 일정이거나 존재하지 않음")
    List<ScheduleStepResponse> putSteps(Jwt accessToken, UUID id, ReplaceStepsRequest request);

    @Operation(
            summary = "여정 코스 더하기",
            description =
                    """
                    여정 일정에 코스를 한 곳 이상 더한다(입력 줄 한 곳, 붙여넣은 여러 곳). **전부 넣거나 하나도 넣지 않는다.**
                    `day`는 여정의 날 중 하루, `time`은 `HH:mm` 벽시계 시각이고 비우면 그날의 "시간 미정"이다.
                    응답은 정렬된(날 → 시각, 없으면 뒤 → 적은 때) 전체 목록이다.

                    **한도: 여정 하나에 100곳, 이름 40자·장소 100자·메모 200자**(서버 설정). 늘리는 쪽만 막는다.
                    편집할 수 있는 사람(소유자·편집 가능)만 된다.
                    """)
    @ApiResponse(responseCode = "201", description = "더한 뒤의 전체 목록")
    @ApiResponse(responseCode = "400", description = "이름이 비었거나 글자 수를 넘음")
    @ApiResponse(
            responseCode = "403",
            description = "보기만·체크만 가능한 자리 — `code: SCHEDULE_VIEW_ONLY`·`SCHEDULE_CHECK_ONLY`")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 일정이거나 존재하지 않음")
    @ApiResponse(
            responseCode = "422",
            description =
                    "여정이 아님(`NOT_ITINERARY`), 여정 기간 밖의 날(`COURSE_STOP_OUT_OF_RANGE`), 100곳을 넘김(`TOO_MANY_COURSE_STOPS`)")
    ResponseEntity<List<CourseStopResponse>> addCourseStops(Jwt accessToken, UUID id, AddCourseStopsRequest request);

    @Operation(
            summary = "여정 코스 한 줄 고치기",
            description =
                    """
                    한 줄을 **통째로** 바꾼다(날·시각·이름·장소·메모). 시각을 비우면 "시간 미정"으로 간다.
                    **날을 바꿀 때만** 여정 기간을 본다 — 기간을 줄여 밖에 남은 줄도 다른 칸은 고칠 수 있다.
                    응답은 정렬된 전체 목록이다.
                    """)
    @ApiResponse(responseCode = "200", description = "고친 뒤의 전체 목록")
    @ApiResponse(responseCode = "400", description = "이름이 비었거나 새로 늘린 글이 한도를 넘음")
    @ApiResponse(responseCode = "403", description = "보기만·체크만 가능한 자리")
    @ApiResponse(responseCode = "404", description = "일정이 없거나 그 일정에 그런 코스가 없음")
    @ApiResponse(responseCode = "422", description = "여정이 아님(`NOT_ITINERARY`), 기간 밖의 날로 옮김(`COURSE_STOP_OUT_OF_RANGE`)")
    List<CourseStopResponse> changeCourseStop(Jwt accessToken, UUID id, UUID stopId, CourseStopRequest request);

    @Operation(summary = "여정 코스 한 줄 지우기", description = "되돌리기는 같은 값으로 코스 더하기를 다시 부른다 — 서버는 지운 줄을 들고 있지 않다.")
    @ApiResponse(responseCode = "204", description = "지웠다")
    @ApiResponse(responseCode = "403", description = "보기만·체크만 가능한 자리")
    @ApiResponse(responseCode = "404", description = "일정이 없거나 그 일정에 그런 코스가 없음")
    @ApiResponse(responseCode = "422", description = "여정이 아님(`NOT_ITINERARY`)")
    ResponseEntity<Void> deleteCourseStop(Jwt accessToken, UUID id, UUID stopId);

    @Operation(
            summary = "단계 체크",
            description =
                    """
                    단계 하나를 체크하거나 되돌린다. **단계를 다 해도 위 일정이 저절로 완료되지 않는다** —
                    마지막 판단은 사람이 한다.
                    반복 일정은 목록(제목·순서)을 계열이 함께 쓰고 체크는 **회차마다** 따로다. 본문의 occurrenceDate(회차의
                    원래 날짜)로 회차를 가리키고, 없으면(옛 앱) "지금 회차" — 사용자 시간대 오늘을 포함해 그 뒤로 시작하는 첫
                    회차(지운 회차는 건너뜀) — 에 적는다. 반복이 아니면 occurrenceDate를 보지 않는다.
                    """)
    @ApiResponse(responseCode = "204", description = "바꿨다")
    @ApiResponse(
            responseCode = "404",
            description = "그 일정에 그런 단계가 없음, 또는 occurrenceDate가 회차가 아님 (code OCCURRENCE_NOT_FOUND)")
    ResponseEntity<Void> patchStep(Jwt accessToken, UUID id, UUID stepId, StepDoneRequest request);

    @Operation(
            summary = "밀린 일 조회",
            description =
                    """
                    마감이 asOf보다 앞인데 아직 체크하지 않은 일정. 예정 탭과 오늘 칸이 맨 위 한 묶음으로 그린다.
                    **asOf는 사용자 시간대의 오늘 0시**다 — 오늘 마감은 아직 밀린 것이 아니다.
                    성격이 할 일·단계인 종류만 센다. 챌린지의 놓친 회차는 오늘로 넘어오지 않는다.
                    반복하는 일정은 빼고 센다. **마감이 asOf 전 90일 안인 것만** 민다 — 그보다 오래된 것은 이 묶음에서만 빠지고 일정은 그대로다.
                    한 번에 100건까지 주고, 잘리기 전의 전체 수(90일 안)를 total로 함께 준다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    OverdueScheduleResponse overdue(Jwt accessToken, OffsetDateTime asOf);
}
