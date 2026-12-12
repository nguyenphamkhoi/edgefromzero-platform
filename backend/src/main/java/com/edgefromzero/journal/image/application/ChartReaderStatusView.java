package com.edgefromzero.journal.image.application;

/** Whether this server reads chart images (JRN-07): the SPA enables "Read from image" only when it does. */
public record ChartReaderStatusView(boolean available) {}
