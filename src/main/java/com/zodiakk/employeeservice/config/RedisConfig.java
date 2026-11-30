package com.zodiakk.employeeservice.config;

import java.util.Collection;

import com.zodiakk.employeeservice.config.minio.MinioProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.GenericJacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import tools.jackson.databind.jsontype.BasicPolymorphicTypeValidator;
import tools.jackson.databind.jsontype.PolymorphicTypeValidator;

import java.time.Duration;
import java.util.Map;

import static com.zodiakk.employeeservice.common.cache.CacheNames.*;

@Slf4j
@Configuration
@EnableCaching
public class RedisConfig implements CachingConfigurer {

    private static final String CACHE_PREFIX = "employee-service:";

    private static final Duration DEFAULT_TTL = Duration.ofMinutes(20);

    private static final Duration DICTIONARY_TTL = Duration.ofMinutes(60);

    private static final Duration PRESIGNED_URL_SAFETY_MARGIN = Duration.ofMinutes(2);

    @Bean
    public CacheManager cacheManager(RedisConnectionFactory connectionFactory, MinioProperties minioProperties) {

        PolymorphicTypeValidator typeValidator =
                BasicPolymorphicTypeValidator.builder()
                        .allowIfSubType("com.zodiakk.employeeservice.employee.dto.")
                        .allowIfSubType("com.zodiakk.employeeservice.employee.entity.enums.")
                        .allowIfSubType(Collection.class)
                        .allowIfSubType(Map.class)
                        .build();

        GenericJacksonJsonRedisSerializer serializer =
                GenericJacksonJsonRedisSerializer.builder()
                        .enableDefaultTyping(typeValidator)
                        .build();

        RedisSerializationContext.SerializationPair<Object> serializationPair =
                RedisSerializationContext.SerializationPair
                        .fromSerializer(serializer);

        RedisCacheConfiguration defaultConfiguration =
                RedisCacheConfiguration.defaultCacheConfig()
                        .entryTtl(DEFAULT_TTL)
                        .disableCachingNullValues()
                        .serializeValuesWith(serializationPair)
                        .prefixCacheNameWith(CACHE_PREFIX);

        Map<String, RedisCacheConfiguration> cacheConfigurations = Map.of(
                EMPLOYEES, createEmployeeConfiguration(serializationPair, minioProperties),
                POSITIONS, createDictionaryConfiguration(serializationPair),
                GRADES, createDictionaryConfiguration(serializationPair),
                DEPARTMENTS, createDictionaryConfiguration(serializationPair),
                SPECIALIZATIONS, createDictionaryConfiguration(serializationPair),
                SKILLS, createDictionaryConfiguration(serializationPair),
                RESPONSIBILITY_TYPES, createDictionaryConfiguration(serializationPair)
        );

        return RedisCacheManager.builder(connectionFactory)
                .cacheDefaults(defaultConfiguration)
                .withInitialCacheConfigurations(cacheConfigurations)
                .build();
    }

    @Override
    public CacheErrorHandler errorHandler() {
        return new CacheErrorHandler() {
            @Override
            public void handleCacheGetError(RuntimeException ex, Cache cache, Object key) {
                log.warn("Cache read failed for {}:{}", cache.getName(), key, ex);
            }

            @Override
            public void handleCachePutError(RuntimeException ex, Cache cache, Object key, Object value) {
                log.warn("Cache write failed for {}:{}", cache.getName(), key, ex);
            }

            @Override
            public void handleCacheEvictError(RuntimeException ex, Cache cache, Object key) {
                log.warn("Cache evict failed for {}:{}", cache.getName(), key, ex);
            }

            @Override
            public void handleCacheClearError(RuntimeException ex, Cache cache) {
                log.warn("Cache clear failed for {}", cache.getName(), ex);
            }
        };
    }

    private RedisCacheConfiguration createDictionaryConfiguration(RedisSerializationContext.SerializationPair<Object> serializationPair) {
        return RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(DICTIONARY_TTL)
                .disableCachingNullValues()
                .serializeValuesWith(serializationPair)
                .prefixCacheNameWith(CACHE_PREFIX);
    }

    private RedisCacheConfiguration createEmployeeConfiguration(
            RedisSerializationContext.SerializationPair<Object> serializationPair,
            MinioProperties minioProperties) {
        return RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(employeeCacheTtl(minioProperties))
                .disableCachingNullValues()
                .serializeValuesWith(serializationPair)
                .prefixCacheNameWith(CACHE_PREFIX);
    }

    private Duration employeeCacheTtl(MinioProperties minioProperties) {
        long ttlSeconds = minioProperties.getPresignTtlSeconds()
                - PRESIGNED_URL_SAFETY_MARGIN.toSeconds();

        return Duration.ofSeconds(Math.max(60L, ttlSeconds));
    }
}