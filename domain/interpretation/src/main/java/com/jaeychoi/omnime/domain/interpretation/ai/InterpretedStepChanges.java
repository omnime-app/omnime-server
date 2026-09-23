package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.List;

import com.jaeychoi.omnime.domain.interpretation.proposal.StepEdits;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepRename;

/**
 * 모델이 {@code STEPS}로 답할 때 드는 칸 — 있는 일정의 하위 작업을 어떻게 할지.
 *
 * <p>일정의 칸을 바꾸는 {@link InterpretedChanges}와 가르는 이유는 <b>대상이 다르기 때문이다.</b>
 * 그쪽은 일정 자체이고 이쪽은 일정에 딸린 목록이라, 한 칸에 두면 "3시로 옮기고 리허설 추가"가 어느 쪽인지
 * 반영하는 자리마다 다시 갈라야 한다.
 *
 * <p>줄은 <b>사용자가 한 말</b>로 가리킨다. 모델은 사용자의 목록을 볼 수 없어 실제 제목을 모른다 —
 * 실제 줄은 서버가 찾는다({@link StepEdits#matchAgainst}).
 */
public record InterpretedStepChanges(
        List<String> add, List<Rename> rename, List<String> remove, List<String> check, List<String> uncheck) {

    public record Rename(String from, String to) {}

    public List<String> additions() {
        return add == null ? List.of() : add;
    }

    /** 더하기 말고 고칠 것. */
    public StepEdits edits() {
        List<StepRename> renames = rename == null
                ? List.of()
                : rename.stream()
                        .filter(item -> item != null)
                        .map(item -> new StepRename(item.from(), item.to()))
                        .toList();
        return new StepEdits(renames, remove, check, uncheck);
    }

    public boolean changesAnything() {
        return !cleanedAdditions().isEmpty() || !edits().isEmpty();
    }

    /** 더하기만 있는가. 그렇다면 옛 앱도 그리는 {@code ADD_STEPS}가 된다. */
    public boolean onlyAdds() {
        return !cleanedAdditions().isEmpty() && edits().isEmpty();
    }

    private List<String> cleanedAdditions() {
        return additions().stream()
                .filter(step -> step != null && !step.isBlank())
                .toList();
    }
}
