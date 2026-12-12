package com.edgefromzero.journal.mistake.application;

import com.edgefromzero.journal.mistake.domain.MistakeGroup;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * One Mistake marked on a Trade: its group and name, the estimated cost in R as a decimal string (null when not
 * estimated), and whether the Mistake is retired (it stays on the Trade but cannot be added anew).
 */
public record TradeMistakeView(
        UUID mistakeId,
        MistakeGroup group,
        String name,
        @Nullable String costR,
        boolean retired) {}
