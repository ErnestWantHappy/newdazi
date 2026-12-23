package com.ruoyi.framework.web.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import com.ruoyi.common.constant.CacheConstants;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.core.redis.RedisCache;

class TokenSessionKickTest
{
    private InMemoryRedisCache redisCache;
    private OnlinePresenceService onlinePresenceService;
    private TokenService tokenService;

    @BeforeEach
    void setUp()
    {
        redisCache = spy(new InMemoryRedisCache());
        onlinePresenceService = mock(OnlinePresenceService.class);
        tokenService = spy(new TokenService());
        ReflectionTestUtils.setField(tokenService, "redisCache", redisCache);
        ReflectionTestUtils.setField(tokenService, "onlinePresenceService", onlinePresenceService);
        ReflectionTestUtils.setField(tokenService, "secret", "abcdefghijklmnopqrstuvwxyz0123456789ABCDEFGH");
        ReflectionTestUtils.setField(tokenService, "expireTime", 120);
        ReflectionTestUtils.setField(tokenService, "refreshThreshold", 60);
        doNothing().when(tokenService).setUserAgent(any());
    }

    @Test
    void postWarmupKickUsesUserIndexWithoutScanningAllRedisKeysAndCleansDeadEntries()
    {
        // 模拟服务已稳定运行 3 小时，超过 125 分钟过渡期。
        ReflectionTestUtils.setField(tokenService, "startupTimeMs",
                System.currentTimeMillis() - TimeUnit.MINUTES.toMillis(180));

        tokenService.refreshToken(loginUser(10L, "tok-10-old"));
        tokenService.refreshToken(loginUser(10L, "tok-10-keep"));
        tokenService.refreshToken(loginUser(20L, "tok-20-other"));
        // 人为塞入一个已过期（objectStore 已无记录）的死令牌索引。
        redisCache.setStore.get(CacheConstants.LOGIN_USER_TOKENS_KEY + "10").add("tok-10-expired");

        int kicked = tokenService.kickUserSessions(10L, "tok-10-keep");

        assertEquals(1, kicked);
        assertNull(redisCache.objectStore.get(CacheConstants.LOGIN_TOKEN_KEY + "tok-10-old"));
        assertTrue(redisCache.objectStore.containsKey(CacheConstants.LOGIN_TOKEN_KEY + "tok-10-keep"));
        assertTrue(redisCache.objectStore.containsKey(CacheConstants.LOGIN_TOKEN_KEY + "tok-20-other"));
        Set<Object> remainingIndex = redisCache.setStore.get(CacheConstants.LOGIN_USER_TOKENS_KEY + "10");
        assertEquals(Collections.singleton("tok-10-keep"), remainingIndex);
        verify(redisCache, never()).scanKeys(anyString(), anyLong());
    }

    @Test
    void warmupPeriodBatchKickFallsBackOnceAcrossAllTargetUsers()
    {
        // 升级前已在线、未进入二级索引的两个旧会话。
        redisCache.objectStore.put(CacheConstants.LOGIN_TOKEN_KEY + "legacy-1", loginUser(101L, "legacy-1"));
        redisCache.objectStore.put(CacheConstants.LOGIN_TOKEN_KEY + "legacy-2", loginUser(102L, "legacy-2"));
        redisCache.objectStore.put(CacheConstants.LOGIN_TOKEN_KEY + "legacy-stay", loginUser(103L, "legacy-stay"));

        int kicked = tokenService.kickUsersSessions(Arrays.asList(101L, 102L, 102L));

        assertEquals(2, kicked);
        assertFalse(redisCache.objectStore.containsKey(CacheConstants.LOGIN_TOKEN_KEY + "legacy-1"));
        assertFalse(redisCache.objectStore.containsKey(CacheConstants.LOGIN_TOKEN_KEY + "legacy-2"));
        assertTrue(redisCache.objectStore.containsKey(CacheConstants.LOGIN_TOKEN_KEY + "legacy-stay"));
        // 整批 2 名用户仅做 1 次 SCAN 兜底，而非按人数 N 次全量扫描。
        verify(redisCache, times(1)).scanKeys(CacheConstants.LOGIN_TOKEN_KEY + "*", 1000L);
    }

    @Test
    void delLoginUserRemovesTokenFromUserIndexSet()
    {
        tokenService.refreshToken(loginUser(55L, "tok-55"));
        assertTrue(redisCache.setStore.get(CacheConstants.LOGIN_USER_TOKENS_KEY + "55").contains("tok-55"));

        tokenService.delLoginUser("tok-55");

        assertFalse(redisCache.objectStore.containsKey(CacheConstants.LOGIN_TOKEN_KEY + "tok-55"));
        assertFalse(redisCache.setStore.get(CacheConstants.LOGIN_USER_TOKENS_KEY + "55").contains("tok-55"));
    }

    @Test
    void kickingUserRemovesAllIndependentTokensFromSameUser()
    {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Login-Client", "0123456789abcdef0123456789abcdef");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        try
        {
            LoginUser first = loginUser(88L, null);
            LoginUser second = loginUser(88L, null);
            tokenService.createLoginToken(first);
            tokenService.createLoginToken(second);

            int kicked = tokenService.kickUserSessions(88L, null);

            assertEquals(2, kicked);
            assertFalse(redisCache.objectStore.containsKey(CacheConstants.LOGIN_TOKEN_KEY + first.getToken()));
            assertFalse(redisCache.objectStore.containsKey(CacheConstants.LOGIN_TOKEN_KEY + second.getToken()));
            assertTrue(redisCache.getCacheSet(CacheConstants.LOGIN_USER_TOKENS_KEY + "88").isEmpty());
        }
        finally
        {
            RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test
    void verifyTokenRefreshesWithinThresholdAndSkipsOutsideThreshold()
    {
        LoginUser user = loginUser(77L, "tok-77");
        user.setExpireTime(System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(61));
        tokenService.verifyToken(user);
        verify(redisCache, never()).setCacheObject(eq(CacheConstants.LOGIN_TOKEN_KEY + "tok-77"), any(), anyInt(), any());

        user.setExpireTime(System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(59));
        tokenService.verifyToken(user);
        verify(redisCache, times(1)).setCacheObject(eq(CacheConstants.LOGIN_TOKEN_KEY + "tok-77"), any(), anyInt(), any());
    }

    @Test
    void concurrentVerifyTokenWritesRedisOnlyOnceWithinLeaseWindow() throws InterruptedException
    {
        long nearExpiry = System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(50);

        int threads = 16;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        try
        {
            for (int i = 0; i < threads; i++)
            {
                // 模拟同一令牌在 Redis 反序列化后被 16 个并发请求同时持有过期前快照。
                LoginUser snapshot = loginUser(66L, "tok-66");
                snapshot.setExpireTime(nearExpiry);
                pool.execute(() -> {
                    ready.countDown();
                    try
                    {
                        start.await();
                        tokenService.verifyToken(snapshot);
                    }
                    catch (InterruptedException ignored)
                    {
                        Thread.currentThread().interrupt();
                    }
                    finally
                    {
                        done.countDown();
                    }
                });
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            assertTrue(done.await(5, TimeUnit.SECONDS));
        }
        finally
        {
            pool.shutdownNow();
        }

        verify(redisCache, times(threads)).setCacheObjectIfAbsent(
                eq(CacheConstants.LOGIN_TOKEN_REFRESH_LOCK_KEY + "tok-66"), eq("1"), eq(60L), eq(TimeUnit.SECONDS));
        verify(redisCache, times(1)).setCacheObject(eq(CacheConstants.LOGIN_TOKEN_KEY + "tok-66"), any(), anyInt(), any());
    }

    @Test
    void verifyTokenRefreshFailureDoesNotBreakNormalRequest()
    {
        LoginUser user = loginUser(99L, "tok-99");
        user.setExpireTime(System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(10));
        doThrow(new RuntimeException("redis timeout"))
                .when(redisCache)
                .setCacheObjectIfAbsent(anyString(), any(), anyLong(), any());

        assertDoesNotThrow(() -> tokenService.verifyToken(user));
    }

    private LoginUser loginUser(long userId, String token)
    {
        LoginUser loginUser = new LoginUser();
        loginUser.setUserId(userId);
        loginUser.setToken(token);
        SysUser user = new SysUser();
        user.setUserId(userId);
        user.setUserName("u" + userId);
        loginUser.setUser(user);
        return loginUser;
    }

    static class InMemoryRedisCache extends RedisCache
    {
        final Map<String, Object> objectStore = new ConcurrentHashMap<>();
        final Map<String, Long> expireAtMs = new ConcurrentHashMap<>();
        final Map<String, Set<Object>> setStore = new ConcurrentHashMap<>();

        @Override
        @SuppressWarnings("unchecked")
        public <T> T getCacheObject(final String key)
        {
            Long exp = expireAtMs.get(key);
            if (exp != null && exp <= System.currentTimeMillis())
            {
                objectStore.remove(key);
                expireAtMs.remove(key);
                return null;
            }
            return (T) objectStore.get(key);
        }

        @Override
        public <T> void setCacheObject(final String key, final T value, final Integer timeout, final TimeUnit timeUnit)
        {
            objectStore.put(key, value);
            if (timeout != null && timeUnit != null)
            {
                expireAtMs.put(key, System.currentTimeMillis() + timeUnit.toMillis(timeout));
            }
        }

        @Override
        public <T> Boolean setCacheObjectIfAbsent(final String key, final T value, final long timeout,
                final TimeUnit timeUnit)
        {
            long now = System.currentTimeMillis();
            long ttlMs = timeUnit.toMillis(timeout);
            boolean[] acquired = { false };
            objectStore.compute(key, (k, existing) -> {
                Long exp = expireAtMs.get(k);
                if (existing == null || (exp != null && exp <= now))
                {
                    acquired[0] = true;
                    expireAtMs.put(k, now + ttlMs);
                    return value;
                }
                return existing;
            });
            return acquired[0];
        }

        @Override
        public boolean deleteObject(final String key)
        {
            expireAtMs.remove(key);
            return objectStore.remove(key) != null;
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> Set<T> getCacheSet(final String key)
        {
            Set<Object> set = setStore.get(key);
            return set == null ? Collections.emptySet() : (Set<T>) new LinkedHashSet<>(set);
        }

        @Override
        public <T> long addCacheSetValue(final String key, final T value)
        {
            Set<Object> set = setStore.computeIfAbsent(key, k -> ConcurrentHashMap.newKeySet());
            return set.add(value) ? 1L : 0L;
        }

        @Override
        public long removeCacheSetValue(final String key, final Object... values)
        {
            Set<Object> set = setStore.get(key);
            if (set == null || values == null)
            {
                return 0L;
            }
            long removed = 0L;
            for (Object value : values)
            {
                if (set.remove(value))
                {
                    removed++;
                }
            }
            return removed;
        }

        @Override
        public boolean expire(final String key, final long timeout, final TimeUnit unit)
        {
            return true;
        }

        @Override
        public Collection<String> scanKeys(final String pattern, final long count)
        {
            List<String> keys = new ArrayList<>();
            for (String key : objectStore.keySet())
            {
                if (key.startsWith(CacheConstants.LOGIN_TOKEN_KEY))
                {
                    keys.add(key);
                }
            }
            return keys;
        }
    }
}
