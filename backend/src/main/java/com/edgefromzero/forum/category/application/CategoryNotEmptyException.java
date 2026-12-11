package com.edgefromzero.forum.category.application;

/** Thrown by the store when {@code threads_category_fk} refused the deletion of a Category that holds Threads. */
public class CategoryNotEmptyException extends RuntimeException {

    public CategoryNotEmptyException(Throwable cause) {
        super("The category holds threads", cause);
    }
}
