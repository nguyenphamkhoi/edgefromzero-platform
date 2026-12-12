package com.edgefromzero.forum.tag.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * A Tag's name, for a new Tag and for a rename (the Slug stays). The limit here is the API's contract; the domain checks
 * 2–30 characters again after trimming.
 */
record TagNameRequest(@NotNull @Size(min = 2, max = 30) String name) {}
