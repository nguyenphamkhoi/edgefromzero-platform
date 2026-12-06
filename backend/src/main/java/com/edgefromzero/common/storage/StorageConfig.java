package com.edgefromzero.common.storage;

import java.nio.file.Path;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Wires the local-disk adapter at {@code platform.storage.root} ({@code FILE_STORAGE_ROOT}). */
@Configuration(proxyBeanMethods = false)
public class StorageConfig {

    @Bean
    @ConditionalOnMissingBean(FileStorage.class)
    public FileStorage fileStorage(@Value("${platform.storage.root}") Path root) {
        return new LocalDiskFileStorage(root);
    }

    /**
     * Locally there is no Caddy: the app serves the public area read-only at {@code /media/**} (plan decision 33).
     * Production serves {@code /media} from Caddy (OPS-07).
     */
    @Configuration(proxyBeanMethods = false)
    @Profile("local")
    static class LocalMediaMapping implements WebMvcConfigurer {

        private final Path publicRoot;

        LocalMediaMapping(@Value("${platform.storage.root}") Path root) {
            this.publicRoot = root.toAbsolutePath().normalize().resolve(Area.PUBLIC.directory());
        }

        @Override
        public void addResourceHandlers(ResourceHandlerRegistry registry) {
            registry.addResourceHandler("/media/**")
                    .addResourceLocations(publicRoot.toUri() + "/")
                    .setCacheControl(CacheControl.maxAge(Duration.ofDays(365))
                            .cachePublic()
                            .immutable());
        }
    }
}
