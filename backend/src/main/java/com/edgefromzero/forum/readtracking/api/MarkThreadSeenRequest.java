package com.edgefromzero.forum.readtracking.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/** The highest Reply number of the shown page the Member has read; 0 = the first post only. */
record MarkThreadSeenRequest(@NotNull @PositiveOrZero Integer lastReadNumber) {}
