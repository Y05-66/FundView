package com.fundanalysis.common.util;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

/**
 * Redis 缓存服务
 * 提供通用的 JSON 序列化/反序列化缓存功能
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RedisCacheService {

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final TradingDayUtil tradingDayUtil;

    private static final String KEY_PREFIX = "fund:";

    /** 非交易时段 TTL 倍数（延长缓存时间） */
    private static final long NON_TRADING_TTL_MULTIPLIER = 5;

    /**
     * 设置缓存
     */
    public <T> void set(String key, T value, long timeout, TimeUnit unit) {
        try {
            String json = objectMapper.writeValueAsString(value);
            redisTemplate.opsForValue().set(KEY_PREFIX + key, json, timeout, unit);
        } catch (JsonProcessingException e) {
            log.warn("Redis缓存序列化失败: {}", e.getMessage());
        }
    }

    /**
     * 设置缓存（自动判断交易时段，非交易时段延长 TTL）
     *
     * @param key 缓存键
     * @param value 缓存值
     * @param tradingTtl 交易时段 TTL
     * @param unit 时间单位
     */
    public <T> void setWithTradingAware(String key, T value, long tradingTtl, TimeUnit unit) {
        long ttl = tradingDayUtil.isTradingHours() ? tradingTtl : tradingTtl * NON_TRADING_TTL_MULTIPLIER;
        set(key, value, ttl, unit);
    }

    /**
     * 获取缓存
     */
    public <T> T get(String key, Class<T> clazz) {
        try {
            String json = redisTemplate.opsForValue().get(KEY_PREFIX + key);
            if (json != null) {
                return objectMapper.readValue(json, clazz);
            }
        } catch (Exception e) {
            log.warn("Redis缓存反序列化失败: {}", e.getMessage());
        }
        return null;
    }

    /**
     * 获取缓存（复杂类型）
     */
    public <T> T get(String key, TypeReference<T> typeRef) {
        try {
            String json = redisTemplate.opsForValue().get(KEY_PREFIX + key);
            if (json != null) {
                return objectMapper.readValue(json, typeRef);
            }
        } catch (Exception e) {
            log.warn("Redis缓存反序列化失败: {}", e.getMessage());
        }
        return null;
    }

    /**
     * 删除缓存
     */
    public void delete(String key) {
        redisTemplate.delete(KEY_PREFIX + key);
    }

    /**
     * 批量删除缓存（按前缀匹配）
     * 使用 SCAN 命令替代 KEYS，避免阻塞 Redis
     */
    public void deleteByPrefix(String prefix) {
        try {
            String pattern = KEY_PREFIX + prefix + "*";
            java.util.Set<String> keys = new java.util.HashSet<>();

            // 使用 SCAN 命令遍历匹配的键
            org.springframework.data.redis.core.ScanOptions options =
                    org.springframework.data.redis.core.ScanOptions.scanOptions().match(pattern).count(100).build();

            try (org.springframework.data.redis.core.Cursor<String> cursor =
                         redisTemplate.scan(options)) {
                while (cursor.hasNext()) {
                    keys.add(cursor.next());
                }
            }

            if (!keys.isEmpty()) {
                redisTemplate.delete(keys);
                log.debug("删除缓存: {}{}*, 共{}个键", KEY_PREFIX, prefix, keys.size());
            }
        } catch (Exception e) {
            log.warn("批量删除缓存失败: {}", e.getMessage());
        }
    }

    /**
     * 检查缓存是否存在
     */
    public boolean hasKey(String key) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(KEY_PREFIX + key));
    }

    /**
     * 获取所有 Redis 键（使用 SCAN 替代 KEYS，避免阻塞）
     */
    public java.util.Set<String> getAllKeys() {
        try {
            java.util.Set<String> keys = new java.util.HashSet<>();
            org.springframework.data.redis.core.ScanOptions options =
                    org.springframework.data.redis.core.ScanOptions.scanOptions().match("*").count(100).build();
            try (org.springframework.data.redis.core.Cursor<String> cursor =
                         redisTemplate.scan(options)) {
                while (cursor.hasNext()) {
                    keys.add(cursor.next());
                }
            }
            return keys;
        } catch (Exception e) {
            log.warn("获取所有 Redis 键失败: {}", e.getMessage());
            return java.util.Set.of();
        }
    }

    /**
     * 删除原始 Redis 键（不带前缀）
     */
    public void deleteRaw(String key) {
        try {
            redisTemplate.delete(key);
        } catch (Exception e) {
            log.warn("删除 Redis 键失败: {}", e.getMessage());
        }
    }
}
