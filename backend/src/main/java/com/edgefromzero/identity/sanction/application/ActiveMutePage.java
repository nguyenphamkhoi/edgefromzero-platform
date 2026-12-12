package com.edgefromzero.identity.sanction.application;

import java.util.List;

/** ADM-04: one page of the active Mutes. */
public record ActiveMutePage(List<ActiveMute> items, int page, int size, long total) {}
