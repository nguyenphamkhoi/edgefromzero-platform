package com.edgefromzero.identity.useradmin.application;

import java.util.List;

/** One page of the account search. */
public record UserPage(List<UserListItem> items, int page, int size, long total) {}
