package com.airline.flightservice.cache;

import com.airline.flightservice.dto.FlightResponse;

import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.Optional;

@Slf4j
@Component
public class FlightCache {

    private static final String KEY_PREFIX =
            "aero:flight:v1:";

    private final StringRedisTemplate redisTemplate;

    private final JsonMapper jsonMapper;

    private final Duration ttl;

    public FlightCache(

            StringRedisTemplate redisTemplate,

            JsonMapper jsonMapper,

            @Value("${app.cache.flight-ttl-seconds:30}")
            long ttlSeconds

    ) {

        this.redisTemplate = redisTemplate;

        this.jsonMapper = jsonMapper;

        this.ttl = Duration.ofSeconds(ttlSeconds);
    }

    // ==========================
    // Read cache
    // ==========================

    public Optional<FlightResponse> get(Long flightId) {

        String key = KEY_PREFIX + flightId;

        try {

            String cachedValue =
                    redisTemplate.opsForValue().get(key);

            if (cachedValue == null) {

                log.debug(
                        "Cache MISS for flight {}",
                        flightId
                );

                return Optional.empty();
            }

            FlightResponse response =
                    jsonMapper.readValue(
                            cachedValue,
                            FlightResponse.class
                    );

            log.debug(
                    "Cache HIT for flight {}",
                    flightId
            );

            return Optional.ofNullable(response);

        } catch (RuntimeException exception) {

            log.warn(
                    "Redis cache read failed for flight {}",
                    flightId
            );

            return Optional.empty();
        }
    }

    // ==========================
    // Populate cache
    // ==========================

    public void put(
            Long flightId,
            FlightResponse response
    ) {

        try {

            String json =
                    jsonMapper.writeValueAsString(response);

            redisTemplate.opsForValue().set(
                    KEY_PREFIX + flightId,
                    json,
                    ttl
            );

        } catch (RuntimeException exception) {

            log.warn(
                    "Redis cache write failed for flight {}",
                    flightId
            );
        }
    }

    // ==========================
    // Evict cache
    // ==========================

    public void evict(Long flightId) {

        try {

            redisTemplate.delete(
                    KEY_PREFIX + flightId
            );

        } catch (RuntimeException exception) {

            log.warn(
                    "Redis cache eviction failed for flight {}",
                    flightId
            );
        }
    }

    // ==========================
    // Evict after DB commit
    // ==========================

    public void evictAfterCommit(Long flightId) {

        if (TransactionSynchronizationManager
                .isActualTransactionActive()

                && TransactionSynchronizationManager
                .isSynchronizationActive()) {

            TransactionSynchronizationManager
                    .registerSynchronization(
                            new TransactionSynchronization() {

                                @Override
                                public void afterCommit() {

                                    evict(flightId);
                                }
                            }
                    );

        } else {

            evict(flightId);
        }
    }
}