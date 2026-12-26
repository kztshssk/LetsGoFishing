package com.letsgofishing.spots.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/// リストの要素の重複の制約が、等しい値だけを違反にし、`null` の要素と空・`null` のリストを通すことを確かめる（spot-registry 要件 2.13、2.14）。
class DistinctElementsTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    private static Set<ConstraintViolation<Holder>> validate(@Nullable List<@Nullable Integer> values) {
        return validator.validate(new Holder(values));
    }

    @Test
    void 等しい値が2つあれば違反にする() {
        Set<ConstraintViolation<Holder>> violations = validate(List.of(90, 90));

        assertThat(violations).singleElement().satisfies(violation -> {
            assertThat(violation.getPropertyPath()).hasToString("values");
            assertThat(violation.getMessage()).isEqualTo("duplicate");
        });
    }

    @Test
    void 離れた位置の等しい値も違反にする() {
        assertThat(validate(List.of(90, 180, 270, 90))).hasSize(1);
    }

    @Test
    void 近い値は通す() {
        assertThat(validate(List.of(85, 95))).isEmpty();
    }

    @Test
    void null_の要素は数えない() {
        assertThat(validate(Arrays.asList(null, 90, null))).isEmpty();
    }

    @Test
    void null_の要素があっても等しい値は違反にする() {
        assertThat(validate(Arrays.asList(90, null, 90))).hasSize(1);
    }

    @Test
    void 空のリストを通す() {
        assertThat(validate(List.of())).isEmpty();
    }

    @Test
    void null_のリストを通す() {
        assertThat(validate(null)).isEmpty();
    }

    /// 制約を付けたフィールドを持つ、検証の対象。
    private record Holder(
            @DistinctElements(message = "duplicate") @Nullable
            List<@Nullable Integer> values) {}
}
