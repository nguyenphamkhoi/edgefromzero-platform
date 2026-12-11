package com.edgefromzero.notification.digest.application;

import com.edgefromzero.notification.digest.domain.DigestFrequency;

/** The Member's digest frequency ({@code WEEKLY} when they never chose one). */
public record DigestSettingsView(DigestFrequency frequency) {}
