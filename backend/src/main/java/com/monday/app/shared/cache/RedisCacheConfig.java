package com.monday.app.shared.cache;

import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.jsontype.BasicPolymorphicTypeValidator;
import com.fasterxml.jackson.databind.jsontype.PolymorphicTypeValidator;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Redis-backed application cache configuration.
 * Activated only when {@code monday.cache.redis.enabled=true} (env: {@code REDIS_CACHE_ENABLED=true}).
 * Shares the same cache region names and TTLs defined in {@link CacheConfig}.
 */
@Configuration
@ConditionalOnProperty(name = "monday.cache.redis.enabled", havingValue = "true")
public class RedisCacheConfig {

    @Bean
    public CacheManager cacheManager(
            RedisConnectionFactory connectionFactory,
            @Value("${monday.cache.redis.key-prefix:monday:cache:}") String keyPrefix) {

        GenericJackson2JsonRedisSerializer valueSerializer = createValueSerializer();
        RedisCacheConfiguration defaultConfig = baseCacheConfig(keyPrefix, Duration.ofMinutes(5), valueSerializer);

        Map<String, RedisCacheConfiguration> perCacheConfigs = new LinkedHashMap<>();
        for (CacheConfig.CacheRegionSpec spec : CacheConfig.cacheRegionSpecs()) {
            perCacheConfigs.put(
                    spec.name(),
                    baseCacheConfig(keyPrefix, spec.ttl(), valueSerializer)
            );
        }

        return RedisCacheManager.builder(connectionFactory)
                .cacheDefaults(defaultConfig)
                .withInitialCacheConfigurations(perCacheConfigs)
                .build();
    }

    static GenericJackson2JsonRedisSerializer createValueSerializer() {
        PolymorphicTypeValidator ptv = BasicPolymorphicTypeValidator.builder()
                .allowIfBaseType(Object.class)
                .build();

        ObjectMapper mapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        GenericJackson2JsonRedisSerializer.registerNullValueSerializer(mapper, null);
        mapper.activateDefaultTyping(ptv, ObjectMapper.DefaultTyping.EVERYTHING, JsonTypeInfo.As.PROPERTY);

        return new GenericJackson2JsonRedisSerializer(mapper);
    }

    private static RedisCacheConfiguration baseCacheConfig(
            String keyPrefix,
            Duration ttl,
            GenericJackson2JsonRedisSerializer valueSerializer) {
        return RedisCacheConfiguration.defaultCacheConfig()
                .prefixCacheNameWith(keyPrefix)
                .entryTtl(ttl)
                .serializeKeysWith(RedisSerializationContext.SerializationPair.fromSerializer(new StringRedisSerializer()))
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(valueSerializer));
    }
}
