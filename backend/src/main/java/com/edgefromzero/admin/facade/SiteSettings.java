package com.edgefromzero.admin.facade;

/**
 * The site settings every module reads (ADM-05, Phase 2 plan decision 23): validated, cached in memory and evicted after
 * an Administrator's change commits. A call runs in the caller's thread, reads only and never writes.
 */
public interface SiteSettings {

    /**
     * The effective value of {@code key}: the stored value, or the key's default when no row holds one or the stored
     * value no longer validates (that case is logged as a warning, without the value).
     */
    <T> T get(SettingKey<T> key);
}
