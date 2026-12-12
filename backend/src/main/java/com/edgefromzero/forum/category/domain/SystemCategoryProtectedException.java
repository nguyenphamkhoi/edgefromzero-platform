package com.edgefromzero.forum.category.domain;

/**
 * A change a System category does not allow: deleting it, or changing who may start Threads or its Q&amp;A mode;
 * answered as {@code 409 CATEGORY_SYSTEM_PROTECTED}.
 */
public class SystemCategoryProtectedException extends RuntimeException {

    public SystemCategoryProtectedException(String message) {
        super(message);
    }
}
