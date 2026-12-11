package com.edgefromzero.journal.setup.application;

import java.util.List;

/** One page of the Member's Setups by name: {@code page} from 0, {@code size} 1–100. */
public record SetupPage(List<SetupView> items, int page, int size, long total) {}
