package com.jaeychoi.omnime.domain.category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

class SharedCategoryColorTest {

    private final SharedCategoryColor shared = new SharedCategoryColor(new InMemorySharedCategoryColors());
    private final UUID userId = UUID.randomUUID();

    @Test
    void startsWithTheDefaultColorUntilChanged() {
        assertThat(shared.colorOf(userId)).isEqualTo("#FFB937");
    }

    @Test
    void keepsTheChangedColorInUppercasePerPerson() {
        assertThat(shared.change(userId, "#e64545")).isEqualTo("#E64545");

        assertThat(shared.colorOf(userId)).isEqualTo("#E64545");
        assertThat(shared.colorOf(UUID.randomUUID())).isEqualTo("#FFB937");
    }

    @Test
    void refusesAnythingButSixDigitHex() {
        assertThatThrownBy(() -> shared.change(userId, "#FFF")).isInstanceOf(InvalidCategoryColorException.class);
        assertThat(shared.colorOf(userId)).isEqualTo("#FFB937");
    }
}
