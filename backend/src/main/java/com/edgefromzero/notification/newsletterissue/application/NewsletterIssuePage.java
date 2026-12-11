package com.edgefromzero.notification.newsletterissue.application;

import java.util.List;

/** One page of issues, newest first: {@code page} from 0, {@code size} 1–100. */
public record NewsletterIssuePage(List<NewsletterIssueListItem> items, int page, int size, long total) {}
