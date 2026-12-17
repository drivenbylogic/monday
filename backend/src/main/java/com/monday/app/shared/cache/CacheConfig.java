package com.monday.app.shared.cache;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.monday.app.security.SecurityUtils;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.cache.interceptor.KeyGenerator;
import org.springframework.cache.support.SimpleCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * Application caching configuration for Monday backend.
 * Uses Caffeine in-memory bounded caches by default ({@code monday.cache.redis.enabled=false}),
 * or delegates to {@link RedisCacheConfig} when {@code monday.cache.redis.enabled=true}.
 * All caches use user-aware key generation to guarantee strict tenant isolation.
 */
@Configuration
@EnableCaching
public class CacheConfig {

    record CacheRegionSpec(String name, Duration ttl, long maxSize) {}

    static List<CacheRegionSpec> cacheRegionSpecs() {
        return List.of(
                // Home dashboard: 3 minutes, 100 entries
                new CacheRegionSpec(CacheNames.HOME_DASHBOARD, Duration.ofMinutes(3), 100),
                // Daily agenda: 30 minutes, 100 entries
                new CacheRegionSpec(CacheNames.TODAY_AGENDA, Duration.ofMinutes(30), 100),
                // AI synthesis & article summaries: 24 hours, 500 entries
                new CacheRegionSpec(CacheNames.AI_SYNTHESIS, Duration.ofHours(24), 500),
                // Administration overview: 5 minutes, 100 entries
                new CacheRegionSpec(CacheNames.ADMIN_OVERVIEW, Duration.ofMinutes(5), 100),
                // Administration obligations: 5 minutes, 100 entries
                new CacheRegionSpec(CacheNames.ADMIN_OBLIGATIONS, Duration.ofMinutes(5), 100),
                // Administration master data (people, dates, gadgets): 15 minutes, 200 entries
                new CacheRegionSpec(CacheNames.ADMIN_MASTER_DATA, Duration.ofMinutes(15), 200),
                // Finance pulse: 3 minutes, 100 entries
                new CacheRegionSpec(CacheNames.FINANCE_PULSE, Duration.ofMinutes(3), 100),
                // Finance safe to spend: 3 minutes, 100 entries
                new CacheRegionSpec(CacheNames.FINANCE_SAFE_TO_SPEND, Duration.ofMinutes(3), 100),
                // Finance burn trajectory: 5 minutes, 100 entries
                new CacheRegionSpec(CacheNames.FINANCE_BURN, Duration.ofMinutes(5), 100),
                // Finance monthly reports: 10 minutes, 100 entries
                new CacheRegionSpec(CacheNames.FINANCE_MONTHLY_REPORT, Duration.ofMinutes(10), 100),
                // Finance reference data (categories, accounts, cards): 30 minutes, 200 entries
                new CacheRegionSpec(CacheNames.FINANCE_REFERENCE, Duration.ofMinutes(30), 200),
                // Projects metrics: 5 minutes, 100 entries
                new CacheRegionSpec(CacheNames.PROJECT_METRICS, Duration.ofMinutes(5), 100),
                // Projects velocity: 5 minutes, 100 entries
                new CacheRegionSpec(CacheNames.PROJECT_VELOCITY, Duration.ofMinutes(5), 100),
                // Vehicle overview: 5 minutes, 100 entries
                new CacheRegionSpec(CacheNames.VEHICLE_OVERVIEW, Duration.ofMinutes(5), 100),
                // Vehicle analytics & outlay: 10 minutes, 100 entries
                new CacheRegionSpec(CacheNames.VEHICLE_ANALYTICS, Duration.ofMinutes(10), 100),
                // Habit analytics: 10 minutes, 100 entries
                new CacheRegionSpec(CacheNames.HABIT_ANALYTICS, Duration.ofMinutes(10), 100),
                // Habit reports & insights: 10 minutes, 100 entries
                new CacheRegionSpec(CacheNames.HABIT_REPORTS, Duration.ofMinutes(10), 100),
                // Habit today view: 5 minutes, 100 entries
                new CacheRegionSpec(CacheNames.HABIT_TODAY, Duration.ofMinutes(5), 100),
                // Habit week view: 5 minutes, 100 entries
                new CacheRegionSpec(CacheNames.HABIT_WEEK, Duration.ofMinutes(5), 100),
                // Global search: 2 minutes, 200 entries
                new CacheRegionSpec(CacheNames.GLOBAL_SEARCH, Duration.ofMinutes(2), 200),
                // Core weather: 30 minutes, 50 entries
                new CacheRegionSpec(CacheNames.CORE_WEATHER, Duration.ofMinutes(30), 50)
        );
    }

    @Bean
    @ConditionalOnProperty(name = "monday.cache.redis.enabled", havingValue = "false", matchIfMissing = true)
    public CacheManager cacheManager() {
        SimpleCacheManager manager = new SimpleCacheManager();
        List<CaffeineCache> caches = cacheRegionSpecs().stream()
                .map(spec -> buildCache(spec.name(), spec.ttl(), spec.maxSize()))
                .toList();

        manager.setCaches(caches);
        manager.afterPropertiesSet();
        return manager;
    }

    private CaffeineCache buildCache(String name, Duration ttl, long maximumSize) {
        return new CaffeineCache(
                name,
                Caffeine.newBuilder()
                        .expireAfterWrite(ttl)
                        .maximumSize(maximumSize)
                        .recordStats()
                        .build()
        );
    }

    /**
     * User-aware KeyGenerator that prefixes all keys with the authenticated user ID.
     * Prevents cross-user data leakage even if multiple users share the same backend process.
     */
    @Bean("userAwareKeyGenerator")
    public KeyGenerator userAwareKeyGenerator() {
        return (target, method, params) -> {
            String userId = SecurityUtils.getCurrentUserId()
                    .map(UUID::toString)
                    .orElse("anonymous");
            StringBuilder sb = new StringBuilder();
            sb.append(userId);
            for (Object param : params) {
                sb.append(":");
                sb.append(param != null ? param.toString() : "null");
            }
            return sb.toString();
        };
    }
}
