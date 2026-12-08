package com.webter.global.validation;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 명확한 비속어가 들어 있는 글을 거절한다. 사용자가 등록하는 글(서비스·리뷰·댓글·일지·소통터 등)에 붙인다. */
@Documented
@Target({ ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT, ElementType.TYPE_USE })
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = Clean.Validator.class)
public @interface Clean {

	String MESSAGE = "사용할 수 없는 표현이 포함되어 있어요. 다른 표현으로 바꿔 주세요.";

	String message() default MESSAGE;

	Class<?>[] groups() default {};

	Class<? extends Payload>[] payload() default {};

	class Validator implements ConstraintValidator<Clean, CharSequence> {

		private final ProfanityFilter filter;

		public Validator(ProfanityFilter filter) {
			this.filter = filter;
		}

		@Override
		public boolean isValid(CharSequence value, ConstraintValidatorContext context) {
			return value == null || !filter.contains(value.toString());
		}

	}

}
