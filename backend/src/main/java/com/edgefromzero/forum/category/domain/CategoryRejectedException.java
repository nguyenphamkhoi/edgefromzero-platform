package com.edgefromzero.forum.category.domain;

/** A Category's fields break a rule; answered as {@code 400 VALIDATION_FAILED}. */
public class CategoryRejectedException extends RuntimeException {

    public CategoryRejectedException(String message) {
        super(message);
    }
}
