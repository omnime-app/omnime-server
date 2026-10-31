package com.jaeychoi.omnime.app.api.config.assistant.roster.shift;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.jaeychoi.omnime.app.api.config.assistant.AssistantKinds;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftCategory;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftTypeRef;
import com.jaeychoi.omnime.support.common.ShiftClock;

import lombok.RequiredArgsConstructor;

/**
 * 내 근무 종류와 그 근무 시간대(개인 근무 서버 설계 8-2). 종류마다 참조({@code k1})·이름·시간대 목록(이름·약칭·시작~끝·다음 날 끝남·휴게)을 준다.
 * 시간대가 없는 종류는 빈 목록이고, 근무 종류가 없으면(지웠으면) 빈 결과에 까닭을 단다. 내 것만 내므로 턴을 오염시키지 않는다.
 */
@RequiredArgsConstructor
public final class ListShiftTypesTool implements AgentTool {
    static final String NO_SHIFT_CATEGORY = "NO_SHIFT_CATEGORY";

    private static final ToolSpec SPEC = new ToolSpec(
            "list_shift_types",
            "The user's own shift categories (근무 종류, their personal calendar) and each one's shift types: name, code,"
                    + " hours, whether it ends the next day, break.",
            List.of(),
            "근무 시간대 보는 중");

    private final ShiftDesk desk;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        List<ShiftCategory> categories = desk.categories(context.principal().userId());
        if (categories.isEmpty()) {
            return ToolOutput.note("not_done", NO_SHIFT_CATEGORY);
        }
        List<ToolEntity> found = new ArrayList<>();
        for (ShiftCategory category : categories) {
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("name", category.name());
            List<Map<String, Object>> types = new ArrayList<>();
            for (ShiftTypeRef type : category.types()) {
                types.add(typeLine(type));
            }
            fields.put("shift_types", types);
            found.add(new ToolEntity(AssistantKinds.SHIFT_CATEGORY, category.id(), fields));
        }
        return ToolOutput.of(found);
    }

    static Map<String, Object> typeLine(ShiftTypeRef type) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("name", type.name());
        line.put("code", type.code());
        line.put("hours", type.start() + "~" + type.end());
        if (ShiftClock.endsNextDay(type.start(), type.end())) {
            line.put("ends_next_day", true);
        }
        if (type.breakMinutes() > 0) {
            line.put("break", ShiftWords.length(type.breakMinutes()));
        }
        return line;
    }
}
