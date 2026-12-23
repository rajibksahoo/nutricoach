package com.nutricoach.forms;

import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.forms.dto.AnswerRequest;
import com.nutricoach.forms.entity.FormAnswer;
import com.nutricoach.forms.entity.FormQuestion;
import com.nutricoach.forms.entity.FormQuestion.Type;
import com.nutricoach.forms.service.FormAnswers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FormAnswersTest {

    @ParameterizedTest
    @CsvSource({"NUMBER,72.5", "NUMBER,-3", "SCALE,1", "SCALE,10", "YES_NO,No", "SINGLE_CHOICE,A", "SHORT_TEXT,hello"})
    void acceptsAnswersThatFit(Type type, String value) {
        assertThat(check(type, value).getFirst().values()).containsExactly(value);
    }

    @ParameterizedTest
    @CsvSource({"NUMBER,seventy", "SCALE,0", "SCALE,11", "SCALE,5.5", "YES_NO,yes", "SINGLE_CHOICE,C"})
    void rejectsAnswersThatDoNot(Type type, String value) {
        assertThatThrownBy(() -> check(type, value)).isInstanceOf(NutriCoachException.class)
                .hasMessage("Please check your answer to: Q");
    }

    @Test
    void onlyAMultipleChoiceTakesSeveralValues() {
        assertThat(check(Type.MULTI_CHOICE, "A", "B").getFirst().values()).containsExactly("A", "B");
        assertThatThrownBy(() -> check(Type.MULTI_CHOICE, "A", "C")).isInstanceOf(NutriCoachException.class);
        assertThatThrownBy(() -> check(Type.SINGLE_CHOICE, "A", "B")).isInstanceOf(NutriCoachException.class);
    }

    @Test
    void blankAnswersCountAsSkipped() {
        assertThat(check(Type.LONG_TEXT, "  ").getFirst().values()).isEmpty();
        assertThatThrownBy(() -> check(Type.LONG_TEXT, "x".repeat(2001))).isInstanceOf(NutriCoachException.class);
    }

    private static List<FormAnswer> check(Type type, String... values) {
        return FormAnswers.check(List.of(new FormQuestion("q", type, "Q", false, List.of("A", "B"), false)),
                List.of(new AnswerRequest("q", List.of(values)), new AnswerRequest("unknown", List.of("x"))));
    }
}
