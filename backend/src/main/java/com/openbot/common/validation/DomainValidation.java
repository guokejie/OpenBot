package com.openbot.common.validation;

import java.util.Set;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.Validator;

public final class DomainValidation {

    private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();

    private DomainValidation() {
    }

    public static <T> T validate(T value) {
        Set<ConstraintViolation<T>> violations = VALIDATOR.validate(value);
        if (violations.isEmpty()) {
            return value;
        }
        String message = violations.stream()
                .map(violation -> violation.getMessage())
                .sorted()
                .findFirst()
                .orElse("领域对象无效");
        throw new ConstraintViolationException(message, violations);
    }
}
