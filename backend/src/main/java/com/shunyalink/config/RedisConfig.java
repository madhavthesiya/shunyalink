package com.shunyalink.config;

import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.StringRedisSerializer;

// Caching is enabled here, next to the CacheManager it needs, not on the main class: slice tests such as
// @WebMvcTest inherit the main class's annotations but not this configuration.
@Configuration
@EnableCaching
public class RedisConfig {

    @Bean
    public RedisTemplate<String, String> redisTemplate(
            RedisConnectionFactory connectionFactory) {

        RedisTemplate<String, String> template = new RedisTemplate<>();
        template.setConnectionFactory(connectionFactory);

        StringRedisSerializer serializer = new StringRedisSerializer();

        template.setKeySerializer(serializer);
        template.setValueSerializer(serializer);
        template.setHashKeySerializer(serializer);
        template.setHashValueSerializer(serializer);

        template.afterPropertiesSet();

        return template;
    }

    @Bean
    public org.springframework.cache.CacheManager cacheManager(RedisConnectionFactory connectionFactory) {
        org.springframework.data.redis.cache.RedisCacheConfiguration config = org.springframework.data.redis.cache.RedisCacheConfiguration.defaultCacheConfig()
            .entryTtl(java.time.Duration.ofHours(1))
            .disableCachingNullValues();

        return org.springframework.data.redis.cache.RedisCacheManager.builder(connectionFactory)
            .cacheDefaults(config)
            // AI roasts are paid LLM calls; one per user per day is plenty
            .withCacheConfiguration("roasts", config.entryTtl(java.time.Duration.ofHours(24)))
            // CodeChef ratings change after a contest, a few times a week at most. Fewer requests also make a block less
            // likely; the last stats read stand in while CodeChef refuses (ADR 0057).
            .withCacheConfiguration("codechef-stats", config.entryTtl(java.time.Duration.ofHours(6)))
            .withCacheConfiguration("codechef-last-known", config.entryTtl(java.time.Duration.ofDays(30)))
            .build();
    }
}