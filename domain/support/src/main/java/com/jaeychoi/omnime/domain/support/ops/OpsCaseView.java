package com.jaeychoi.omnime.domain.support.ops;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 운영 채널에 보일 건 하나. 채널이 무엇인지는 모른다 — 어댑터가 이것을 그 채널의 메시지 모양으로 옮긴다. 여기 실리는 글은 이미 가렸다
 * ({@link OpsMasking}).
 *
 * @param drafts 사용자에게 보낼 말 — 버튼마다 무엇이 나가는지 운영자가 보고 누른다
 * @param buttons 비어 있으면 닫힌 건이다
 */
public record OpsCaseView(
        String title,
        Tone tone,
        String body,
        List<Field> fields,
        List<Draft> drafts,
        List<Button> buttons,
        Optional<String> footer) {

    /** 띠 색의 뜻. */
    public enum Tone {
        /** 사람을 기다린다. */
        WAITING,
        /** 신고·조치. */
        DANGER,
        /** 닫혔다. */
        DONE
    }

    public enum Style {
        PRIMARY,
        SECONDARY,
        SUCCESS,
        DANGER
    }

    public record Field(String name, String value) {
        public Field {
            Objects.requireNonNull(name, "name");
            value = value == null || value.isBlank() ? "-" : value;
        }
    }

    public record Draft(String label, String text) {}

    /** @param id 버튼이 눌리면 돌아올 글자({@link ButtonIds}) */
    public record Button(String id, String label, Style style) {}

    public OpsCaseView {
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(tone, "tone");
        body = body == null ? "" : body;
        fields = List.copyOf(fields);
        drafts = List.copyOf(drafts);
        buttons = List.copyOf(buttons);
        footer = footer == null ? Optional.empty() : footer;
    }
}
