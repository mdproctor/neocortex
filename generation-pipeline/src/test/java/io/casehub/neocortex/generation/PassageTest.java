package io.casehub.neocortex.generation;

import io.casehub.neocortex.mindmap.AnnotatedPassage;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PassageTest {

    @Test
    void passageRequiresNonBlankText() {
        assertThatThrownBy(() -> new Passage(""))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Passage(null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void convenienceConstructorSetsDefaults() {
        var p = new Passage("some text");
        assertThat(p.text()).isEqualTo("some text");
        assertThat(p.source()).isNull();
        assertThat(p.category()).isNull();
        assertThat(p.dateHint()).isNull();
    }

    @Test
    void annotatedPassageDefensiveCopy() {
        var ap = new AnnotatedPassage("text",
                                      new java.util.ArrayList<>(),
                                      new java.util.ArrayList<>(),
                                      new java.util.ArrayList<>(),
                                      null, null, null);
        assertThatThrownBy(() -> ap.trieMatches().add(null))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
