package com.edgefromzero.admin.sitesettings.application;

import java.util.UUID;

/** The Administrator acting, and the request's address for the audit entry (null when there is none). */
public record StaffActor(UUID id, String ip) {}
