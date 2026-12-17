package com.monday.app.shared.cache;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cache.CacheManager;
import org.springframework.cache.support.NullValue;
import org.springframework.cache.support.SimpleCacheManager;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class RedisCacheConfigTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(CacheConfig.class, RedisCacheConfig.class);

    record SampleRecord(
            UUID id,
            String name,
            LocalDate date,
            Instant createdAt,
            BigDecimal amount,
            List<String> tags,
            Map<String, Integer> counts
    ) {}

    @Test
    @DisplayName("Uses Caffeine SimpleCacheManager by default when monday.cache.redis.enabled is unset")
    void defaultsToCaffeineCacheManager() {
        contextRunner.run(context -> {
            assertThat(context).hasSingleBean(CacheManager.class);
            assertThat(context.getBean(CacheManager.class)).isInstanceOf(SimpleCacheManager.class);
            assertThat(context).doesNotHaveBean(RedisCacheConfig.class);
        });
    }

    @Test
    @DisplayName("Uses Caffeine SimpleCacheManager when monday.cache.redis.enabled=false")
    void usesCaffeineWhenDisabled() {
        contextRunner
                .withPropertyValues("monday.cache.redis.enabled=false")
                .run(context -> {
                    assertThat(context).hasSingleBean(CacheManager.class);
                    assertThat(context.getBean(CacheManager.class)).isInstanceOf(SimpleCacheManager.class);
                    assertThat(context).doesNotHaveBean(RedisCacheConfig.class);
                });
    }

    @Test
    @DisplayName("Uses RedisCacheManager with all 21 regions when monday.cache.redis.enabled=true")
    void usesRedisWhenEnabled() {
        RedisConnectionFactory connectionFactory = mock(RedisConnectionFactory.class);

        contextRunner
                .withBean(RedisConnectionFactory.class, () -> connectionFactory)
                .withPropertyValues(
                        "monday.cache.redis.enabled=true",
                        "monday.cache.redis.key-prefix=monday:test:"
                )
                .run(context -> {
                    assertThat(context).hasSingleBean(CacheManager.class);
                    assertThat(context).hasSingleBean(RedisCacheConfig.class);
                    CacheManager manager = context.getBean(CacheManager.class);
                    assertThat(manager).isInstanceOf(RedisCacheManager.class);

                    RedisCacheManager redisManager = (RedisCacheManager) manager;
                    Map<String, RedisCacheConfiguration> configs = redisManager.getCacheConfigurations();
                    assertThat(configs.keySet()).containsExactlyInAnyOrderElementsOf(
                            CacheConfig.cacheRegionSpecs().stream()
                                    .map(CacheConfig.CacheRegionSpec::name)
                                    .toList()
                    );

                    for (CacheConfig.CacheRegionSpec spec : CacheConfig.cacheRegionSpecs()) {
                        RedisCacheConfiguration cfg = configs.get(spec.name());
                        assertThat(cfg).isNotNull();
                        assertThat(cfg.getTtl()).isEqualTo(spec.ttl());
                        assertThat(cfg.getKeyPrefixFor(spec.name())).isEqualTo("monday:test:" + spec.name() + "::");
                    }
                });
    }

    @Test
    @DisplayName("Redis value serializer round-trips Java records, time types, collections, strings, and NullValue")
    void valueSerializer_roundTripsRecordsAndNullValue() {
        GenericJackson2JsonRedisSerializer serializer = RedisCacheConfig.createValueSerializer();

        SampleRecord original = new SampleRecord(
                UUID.randomUUID(),
                "Dashboard",
                LocalDate.of(2026, 12, 17),
                Instant.parse("2026-12-17T06:00:00Z"),
                new BigDecimal("1234.56"),
                List.of("alpha", "beta"),
                Map.of("tasks", 3)
        );

        byte[] serializedRecord = serializer.serialize(original);
        Object deserializedRecord = serializer.deserialize(serializedRecord);
        assertThat(deserializedRecord).isInstanceOf(SampleRecord.class).isEqualTo(original);

        byte[] serializedString = serializer.serialize("cached-summary");
        assertThat(serializer.deserialize(serializedString)).isEqualTo("cached-summary");

        byte[] serializedNull = serializer.serialize(NullValue.INSTANCE);
        assertThat(serializer.deserialize(serializedNull)).isInstanceOf(NullValue.class);
    }
}
