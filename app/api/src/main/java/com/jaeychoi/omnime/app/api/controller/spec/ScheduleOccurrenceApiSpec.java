package com.jaeychoi.omnime.app.api.controller.spec;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.ScheduleController.UpdateScheduleRequest;
import com.jaeychoi.omnime.app.api.controller.ScheduleOccurrenceController.OccurrenceResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleOccurrenceController.ReviseOccurrenceRequest;
import com.jaeychoi.omnime.app.api.controller.ScheduleOccurrenceController.SeriesEditPreviewResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleOccurrenceController.SplitResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Schedule occurrence", description = "반복 일정의 회차 하나 — 이 일정만 / 앞으로 전부 / 원래대로")
public interface ScheduleOccurrenceApiSpec {

    @Operation(
            summary = "이 회차만 바꾸기",
            description =
                    """
                    반복 계열의 회차 하나를 바꾼다(편집 화면의 "이 일정만"). {date}는 회차의 원래 날짜(사용자 프로필 시간대)다.
                    본문은 그 회차의 모습 전체이고, 계열에서 나오는 원래 회차와 **다른 칸만** 예외로 남는다 — 전부 같으면 예외가
                    없어진다(원래대로). 시각은 순간으로 견준다. 이미 지운 회차면 되살리며 고친다. 같은 요청을 두 번 보내도 같다.
                    종일로 옮기며 endAt을 비우면 계열 한 회차의 길이(없으면 하루)로 채운다. location이 빈 글이면 "이 회차는 장소 없음".
                    쓰면 계열의 version·updated_at이 오른다 — 그 사이 계열이 고쳐졌으면 409(다시 읽고 다시 시도).
                    """)
    @ApiResponse(responseCode = "200", description = "바꿨다(예외가 없어졌으면 override가 null)")
    @ApiResponse(responseCode = "400", description = "끝이 시작보다 앞섬·종일이 아닌데 끝이 없음·제목이 비었거나 255자 초과")
    @ApiResponse(responseCode = "404", description = "일정이 없거나 남의 것, 또는 그 날짜가 지금 규칙의 회차가 아님 (code OCCURRENCE_NOT_FOUND)")
    @ApiResponse(responseCode = "403", description = "가져온 일정·근무표의 근무 (code SCHEDULE_READ_ONLY)")
    @ApiResponse(responseCode = "409", description = "같은 계열을 다른 요청이 먼저 고침")
    @ApiResponse(
            responseCode = "422",
            description = "반복이 아님 (SCHEDULE_NOT_RECURRING) · 원래 날짜에서 366일 넘게 옮김 (OCCURRENCE_MOVE_TOO_FAR) ·"
                    + " 계열 하나에 예외 500개 초과 (TOO_MANY_OCCURRENCE_OVERRIDES)")
    OccurrenceResponse revise(Jwt accessToken, UUID id, LocalDate date, ReviseOccurrenceRequest request);

    @Operation(
            summary = "이 회차만 지우기",
            description =
                    """
                    반복 계열의 회차 하나를 지운다. 옮김·이름은 버리고 지운 표시만 남는다. 두 번 불러도 204다.
                    완료 기록·하위 작업 체크는 지우지 않는다(원래대로 되돌리면 그대로 보인다). 남은 회차가 없어져도 막지 않는다.
                    """)
    @ApiResponse(responseCode = "204", description = "지웠거나 이미 지워져 있었다")
    @ApiResponse(responseCode = "404", description = "일정이 없거나 남의 것, 또는 그 날짜가 회차가 아님 (code OCCURRENCE_NOT_FOUND)")
    @ApiResponse(responseCode = "403", description = "가져온 일정·근무표의 근무 (code SCHEDULE_READ_ONLY)")
    @ApiResponse(responseCode = "409", description = "동시 수정")
    @ApiResponse(responseCode = "422", description = "반복이 아님 (SCHEDULE_NOT_RECURRING) · 예외 500개 초과")
    ResponseEntity<Void> cancel(Jwt accessToken, UUID id, LocalDate date);

    @Operation(
            summary = "회차를 원래대로",
            description = "그 회차의 예외(지움·옮김·이름·장소)를 없앤다. 없으면 그대로 204다. 날짜가 지금 규칙의 회차가 아니어도 204다 — 지울 것이 없다. 기한이 없다.")
    @ApiResponse(responseCode = "204", description = "원래대로다")
    @ApiResponse(responseCode = "404", description = "일정이 없거나 남의 것")
    ResponseEntity<Void> restore(Jwt accessToken, UUID id, LocalDate date);

    @Operation(
            summary = "이 일정부터 앞으로 전부",
            description =
                    """
                    그 회차부터 새 계열로 쪼갠다. 옛 계열은 전날에 끝나고(recurrenceEndAt = 그날 0시 − 1초, 사용자 시간대),
                    새 계열은 옛 계열의 칸을 복사한 위에 본문(PATCH /v1/schedules/{id}와 같은 모양)을 얹는다. 새 계열의 첫 회차는
                    그날의 원래 회차 시각이다(본문이 startAt을 주면 그것). interpretationId와 외부 캘린더 짝은 복사하지 않는다.
                    원래 날짜가 그날이거나 뒤인 회차 예외·완료 기록은 새 계열로 옮겨 가고, 하위 작업 목록은 같은 제목·순서로 새로 만든다.
                    그날이 계열의 첫 회차면 쪼개지 않고 계열을 고친다(previous는 null). 같은 요청을 두 번 보내면 두 번째는 404다.
                    챌린지·기념일 종류(또는 처음 해를 적은 매년 계열)는 쪼갤 수 없다 — 앱은 이 선택지를 숨긴다.
                    """)
    @ApiResponse(responseCode = "200", description = "쪼갰다(또는 첫 회차라 계열을 고쳤다)")
    @ApiResponse(responseCode = "400", description = "본문의 일정 칸이 잘못됨")
    @ApiResponse(responseCode = "402", description = "메모가 소유자의 요금제 한도를 넘음 (code SCHEDULE_NOTES_LIMIT)")
    @ApiResponse(responseCode = "404", description = "일정이 없거나 남의 것, 또는 그 날짜가 회차가 아님 (code OCCURRENCE_NOT_FOUND)")
    @ApiResponse(responseCode = "403", description = "가져온 일정·근무표의 근무 (code SCHEDULE_READ_ONLY)")
    @ApiResponse(responseCode = "409", description = "동시 수정")
    @ApiResponse(
            responseCode = "422",
            description = "반복이 아님 (SCHEDULE_NOT_RECURRING) · 쪼갤 수 없는 계열 (SPLIT_NOT_SUPPORTED)")
    SplitResponse split(Jwt accessToken, UUID id, LocalDate date, UpdateScheduleRequest request);

    @Operation(
            summary = "모든 회차 수정 미리 보기",
            description =
                    """
                    PATCH /v1/schedules/{id}로 보낼 본문을 그대로 받아, 저장하면 **원래대로 돌아가는(사라지는) 회차 예외**를 돌려준다.
                    저장하지 않는다. 새 앱이 저장 전에 "따로 바꾼 회차 N개가 원래대로 돌아가요"를 보여 줄 때 쓴다.
                    규칙은 실제 저장과 같다 — 요일·주기·첫날·끝·처음 해가 바뀌어 새 규칙에 없는 날짜의 예외, 반복을 끄면 전부.
                    """)
    @ApiResponse(responseCode = "200", description = "사라질 예외 목록(없으면 droppedCount 0)")
    @ApiResponse(responseCode = "400", description = "본문의 일정 칸이 잘못됨")
    @ApiResponse(responseCode = "404", description = "일정이 없거나 남의 것")
    @ApiResponse(responseCode = "403", description = "가져온 일정·근무표의 근무 (code SCHEDULE_READ_ONLY)")
    SeriesEditPreviewResponse previewSeriesEdit(Jwt accessToken, UUID id, UpdateScheduleRequest request);
}
