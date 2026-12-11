package com.edgefromzero.admin.sitesettings.api;

import com.edgefromzero.admin.sitesettings.application.SettingView;
import java.util.List;

/** Every known setting with its effective value. */
record SiteSettingsResponse(List<SettingView> settings) {}
