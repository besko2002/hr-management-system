package com.example.hr.auth;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Clock;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RedisLoginThrottleOutageTest {

    @Test
    void unavailableRedisDoesNotDisableLoginChecks() {
        var redis = mock(StringRedisTemplate.class);
        when(redis.opsForValue()).thenThrow(new RedisConnectionFailureException("offline"));
        when(redis.execute(any(RedisScript.class), anyList(), any(), any()))
                .thenThrow(new RedisConnectionFailureException("offline"));
        var throttle = new RedisLoginThrottle(redis, 5, Duration.ofMinutes(15), 10,
                Duration.ofMinutes(15), Clock.systemUTC());

        assertThatThrownBy(() -> throttle.lockedUntil("student@example.test"))
                .isInstanceOf(LoginThrottleUnavailableException.class);
        assertThatThrownBy(() -> throttle.isBlocked("student@example.test", "127.0.0.1"))
                .isInstanceOf(LoginThrottleUnavailableException.class);
    }
}
