package com.edgefromzero.content.redirect.application;

import java.util.List;

/** One page of the Redirect list: {@code page} from 0, {@code size} 1–100. */
public record RedirectPage(List<RedirectView> items, int page, int size, long total) {}
