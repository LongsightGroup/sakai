/**
 * Copyright (c) 2026 The Apereo Foundation
 *
 * Licensed under the Educational Community License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *             http://opensource.org/licenses/ecl2
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.sakaiproject.user.impl;

import java.time.Clock;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import org.sakaiproject.component.api.ServerConfigurationService;
import org.sakaiproject.user.api.AuthenticationThrottledException;

import lombok.Setter;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;

/** Node-local backoff for password evidence only. No source-address limits. */
@Slf4j
public class PasswordLoginBackoff {
    private static final int DEFAULT_THRESHOLD = 5;
    private static final int DEFAULT_WINDOW_SECONDS = 900;
    private static final int DEFAULT_MAX_DELAY_SECONDS = 16;
    private static final String INVALID_LOGIN = "Invalid Login: Either user not found or password incorrect.";

    @Setter private ServerConfigurationService serverConfigurationService;
    @Setter private Clock clock = Clock.systemUTC();

    private Cache<String, Attempts> cache;
    private int threshold;
    private long windowMillis;
    private long maxDelayMillis;

    public void init() {
        threshold = serverConfigurationService.getInt("login.password.backoff.threshold", DEFAULT_THRESHOLD);
        if (threshold < 1 || threshold > 100) {
            log.warn("Invalid login.password.backoff.threshold {}, using {}", threshold, DEFAULT_THRESHOLD);
            threshold = DEFAULT_THRESHOLD;
        }
        windowMillis = TimeUnit.SECONDS.toMillis(windowSeconds(serverConfigurationService));
        maxDelayMillis = TimeUnit.SECONDS.toMillis(maxDelaySeconds(serverConfigurationService));
        cache = CacheBuilder.newBuilder()
                .maximumSize(100_000)
                .expireAfterWrite(windowMillis, TimeUnit.MILLISECONDS)
                .build();
    }

    public static int windowSeconds(ServerConfigurationService serverConfigurationService) {
        int maxDelaySeconds = maxDelaySeconds(serverConfigurationService);
        int windowSeconds = serverConfigurationService.getInt("login.password.backoff.windowSeconds", DEFAULT_WINDOW_SECONDS);
        if (windowSeconds <= maxDelaySeconds) {
            log.warn("Invalid login.password.backoff.windowSeconds {}, must exceed maxDelaySeconds {}; using {}",
                    windowSeconds, maxDelaySeconds, DEFAULT_WINDOW_SECONDS);
            return DEFAULT_WINDOW_SECONDS;
        }
        return windowSeconds;
    }

    private static int maxDelaySeconds(ServerConfigurationService serverConfigurationService) {
        int maxDelaySeconds = serverConfigurationService.getInt("login.password.backoff.maxDelaySeconds", DEFAULT_MAX_DELAY_SECONDS);
        if (maxDelaySeconds < 2 || maxDelaySeconds > DEFAULT_MAX_DELAY_SECONDS) {
            log.warn("Invalid login.password.backoff.maxDelaySeconds {}, using {}", maxDelaySeconds, DEFAULT_MAX_DELAY_SECONDS);
            return DEFAULT_MAX_DELAY_SECONDS;
        }
        return maxDelaySeconds;
    }

    /** Reject paused requests before they can inspect or evict credential cache entries. */
    public void check(String accountKey) throws AuthenticationThrottledException {
        Attempts previous = cache.getIfPresent(accountKey);
        if (previous != null && clock.millis() < previous.getBlockedUntil()) {
            throw paused(accountKey);
        }
    }

    /** Reserve before checking the password so concurrent requests share the same allowance. */
    public void reserve(String accountKey) throws AuthenticationThrottledException {
        AtomicBoolean denied = new AtomicBoolean();
        cache.asMap().compute(accountKey, (key, previous) -> {
            long now = clock.millis();
            if (previous != null && now < previous.getBlockedUntil()) {
                denied.set(true);
                return previous;
            }
            int failures = previous == null || now - previous.getLastAttempt() >= windowMillis
                    ? 1 : Math.min(previous.getFailures() + 1, threshold + 5);
            long delay = failures < threshold ? 0
                    : Math.min(2000L << Math.min(failures - threshold, 5), maxDelayMillis);
            return new Attempts(failures, now, now + delay);
        });
        if (denied.get()) {
            throw paused(accountKey);
        }
    }

    public void clear(String accountKey) {
        cache.invalidate(accountKey);
    }

    private static AuthenticationThrottledException paused(String accountKey) {
        log.info("Throttled password login for account key {}", accountKey);
        return new AuthenticationThrottledException(INVALID_LOGIN);
    }

    @Value
    private static class Attempts {
        int failures;
        long lastAttempt;
        long blockedUntil;
    }
}
