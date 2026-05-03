package com.citycomplaints.service;

import java.time.Duration;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.ReactiveRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Layer 1 of the 3-layer grouping pipeline: Redis H3 geo-hash cache.
 * Mirrors Python's app/services/redis_cache.py.
 *
 * Cache key: "{tenantId}:{category}:{h3CellInt}"
 * Value:      Redis SET of complaint UUID strings
 * TTL:        groupingWindowDays × 86400 seconds
 *
 * All Redis errors are swallowed — the cache is a performance optimisation.
 * A Redis outage degrades to full PostGIS scans but never breaks the API.
 *
 * Uses ReactiveRedisTemplate with .block() — safe with Java 21 virtual threads.
 */
@Service
public class RedisCacheService {

    private static final Logger log = LoggerFactory.getLogger(RedisCacheService.class);

    private final ReactiveRedisTemplate<String, String> redis;

    public RedisCacheService(ReactiveRedisTemplate<String, String> redis) {
        this.redis = redis;
    }

    private static String key(UUID tenantId, String category, long h3Cell) {
        return tenantId + ":" + category + ":" + h3Cell;
    }

    /**
     * Return UUIDs of complaints previously seen in this H3 cell + category.
     * Returns an empty set on cache miss or any Redis error.
     */
    public Set<String> cacheLookup(UUID tenantId, String category, long h3Cell) {
        String cacheKey = key(tenantId, category, h3Cell);
        try {
            Set<String> members = redis.opsForSet().members(cacheKey).collect(java.util.stream.Collectors.toSet()).block();
            if (members == null || members.isEmpty()) {
                log.debug("redis_cache_miss key={}", cacheKey);
                return Set.of();
            }
            log.debug("redis_cache_hit key={} candidate_count={}", cacheKey, members.size());
            return members;
        } catch (Exception e) {
            log.warn("redis_cache_lookup_failed key={} error={}", cacheKey, e.getMessage());
            return Set.of();
        }
    }

    /**
     * Add a complaint ID to the H3 cell cache and refresh the TTL.
     * Uses a pipeline (SADD + EXPIRE in one round-trip). Non-fatal on error.
     */
    public void cacheAdd(UUID tenantId, String category, long h3Cell, UUID complaintId, int ttlSeconds) {
        String cacheKey = key(tenantId, category, h3Cell);
        try {
            redis.opsForSet().add(cacheKey, complaintId.toString()).block();
            redis.expire(cacheKey, Duration.ofSeconds(ttlSeconds)).block();
            log.debug("redis_cache_updated key={} complaint_id={} ttl_s={}", cacheKey, complaintId, ttlSeconds);
        } catch (Exception e) {
            log.warn("redis_cache_add_failed key={} complaint_id={} error={}", cacheKey, complaintId, e.getMessage());
        }
    }
}
