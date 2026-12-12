package com.edgefromzero.forum.category.application;

/** The editable fields of a Category as the request sent them; the domain checks them. */
public record CategoryCommand(
        String name, String description, Integer position, String colour, String whoCanStart, Boolean qaMode) {}
