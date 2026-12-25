package com.letsgofishing.spots.adapter.in.web;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/// リストの要素に等しい値が 2 つ以上ないことを確かめる制約（spot-registry 要件 2.13、2.14）。
///
/// 等しさは [Object#equals(Object)] で比べるので、近い値（例: 85 と 95）は重複にしない。
/// `null` の要素は数えない: 欠けた要素は要素の `@NotNull` が咎めるので、同じ入力でエラーを二重に出さない。
/// 空と `null` のリストは通す（件数は `@NotEmpty` と `@Size` が見る）。
@Documented
@Constraint(validatedBy = DistinctElements.Validator.class)
@Target(FIELD)
@Retention(RUNTIME)
@interface DistinctElements {

    String message();

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    /// [DistinctElements] の検証器。
    class Validator implements ConstraintValidator<DistinctElements, List<?>> {

        @Override
        public boolean isValid(@Nullable List<?> value, ConstraintValidatorContext context) {
            if (value == null) {
                return true;
            }
            Set<Object> seen = new HashSet<>();
            for (Object element : value) {
                if (element != null && !seen.add(element)) {
                    return false;
                }
            }
            return true;
        }
    }
}
