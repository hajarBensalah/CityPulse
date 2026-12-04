package dev.citypulse.app;

import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * In-process caching for published, read-only analytics. Each cache is keyed by
 * the live published run_id (see the Gistar / cluster adapters), so a new
 * {@code ops.publish()} changes the key and old entries are never served: no
 * explicit eviction is needed.
 */
@Configuration
@EnableCaching
class CacheConfig {

    @Bean
    CacheManager cacheManager() {
        return new ConcurrentMapCacheManager("gistarFamily", "clusterList", "cellCrashes");
    }
}
