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

/// 文字列の長さを Unicode のコードポイントで数えて上限を確かめる制約（research.md「文字数は Unicode のコードポイントで数える」）。
///
/// `@Size` は UTF-16 の単位で数えるため、絵文字が2文字になる。PostgreSQL の `varchar(n)` とドメインの値オブジェクトにそろえて、
/// [String#codePointCount(int, int)] で数える。`null` は通す（必須かどうかは `@NotNull` で確かめる）。
@Documented
@Constraint(validatedBy = MaxCodePoints.Validator.class)
@Target(FIELD)
@Retention(RUNTIME)
@interface MaxCodePoints {

    /// 最大の長さ（コードポイント）。
    int value();

    String message();

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    /// [MaxCodePoints] の検証器。
    class Validator implements ConstraintValidator<MaxCodePoints, String> {

        private int max;

        @Override
        public void initialize(MaxCodePoints constraint) {
            this.max = constraint.value();
        }

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            return value == null || value.codePointCount(0, value.length()) <= max;
        }
    }
}
