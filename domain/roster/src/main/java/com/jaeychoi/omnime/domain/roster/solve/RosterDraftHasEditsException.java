package com.jaeychoi.omnime.domain.roster.solve;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 대안을 고르면 다듬기에서 직접 고친 칸이 사라진다 — 묻고 버린다(화면 1절 "고친 것은 버림 — 묻고", 409 {@code ROSTER_DRAFT_HAS_EDITS}).
 * {@code discardEdits: true}로 다시 보내면 버린다.
 *
 * @see ChooseRosterCandidate
 */
public class RosterDraftHasEditsException extends DomainException {

    private final int manualCells;

    public RosterDraftHasEditsException(UUID rosterId, int manualCells) {
        super("roster " + rosterId + " has " + manualCells + " manual cells that choosing would discard");
        this.manualCells = manualCells;
    }

    /** 사라질 직접 고친 칸 수. */
    public int manualCells() {
        return manualCells;
    }
}
