package com.eventhub.eventhub_backend.config;

import com.eventhub.eventhub_backend.event.dto.response.EventResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.Jackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;

import java.time.Duration;

/**
 * Cache cho đọc nhiều ghi ít. Hiện chỉ cache chi tiết sự kiện public ({@link #PUBLIC_EVENT_DETAIL}),
 * xóa khi sự kiện được sửa/publish/hủy/hoàn tất (xem EventServiceImpl).
 *
 * <p>Bật Redis ({@code eventhub.redis.enabled=true}): cache dùng chung giữa các instance, có TTL.
 * Tắt: cache trong JVM, không TTL, chỉ dùng cho local/test một instance.
 * Không cache số vé còn lại: số đó đọc thẳng từ DB vì đổi liên tục.
 */
@Configuration
@EnableCaching
public class CacheConfig {

    public static final String PUBLIC_EVENT_DETAIL = "publicEventDetail";

    @Bean
    @ConditionalOnProperty(name = "eventhub.redis.enabled", havingValue = "true")
    public CacheManager redisCacheManager(RedisConnectionFactory connectionFactory,
                                          @Value("${eventhub.cache.public-event-ttl:PT10M}") Duration ttl) {
        ObjectMapper mapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        RedisCacheConfiguration eventDetail = RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(ttl)
                .prefixCacheNameWith("eventhub:cache:")
                .disableCachingNullValues()
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(
                        new Jackson2JsonRedisSerializer<>(mapper, EventResponse.class)));
        return RedisCacheManager.builder(connectionFactory)
                .withCacheConfiguration(PUBLIC_EVENT_DETAIL, eventDetail)
                .disableCreateOnMissingCache()
                .build();
    }

    @Bean
    @ConditionalOnProperty(name = "eventhub.redis.enabled", havingValue = "false", matchIfMissing = true)
    public CacheManager inMemoryCacheManager() {
        ConcurrentMapCacheManager manager = new ConcurrentMapCacheManager(PUBLIC_EVENT_DETAIL);
        manager.setAllowNullValues(false);
        return manager;
    }
}
