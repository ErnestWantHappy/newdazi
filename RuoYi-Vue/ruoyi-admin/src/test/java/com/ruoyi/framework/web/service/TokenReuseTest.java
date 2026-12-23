package com.ruoyi.framework.web.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.util.Set;
import org.junit.jupiter.api.*;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import com.ruoyi.common.constant.CacheConstants;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;

class TokenReuseTest
{
    private TokenSessionKickTest.InMemoryRedisCache cache;
    private TokenService service;

    @BeforeEach
    void setup()
    {
        cache = new TokenSessionKickTest.InMemoryRedisCache();
        OnlinePresenceService onlinePresenceService = mock(OnlinePresenceService.class);
        service = spy(new TokenService());
        ReflectionTestUtils.setField(service, "redisCache", cache);
        ReflectionTestUtils.setField(service, "onlinePresenceService", onlinePresenceService);
        ReflectionTestUtils.setField(service, "secret", "abcdefghijklmnopqrstuvwxyz0123456789ABCDEFGH");
        ReflectionTestUtils.setField(service, "expireTime", 120);
        ReflectionTestUtils.setField(service, "refreshThreshold", 60);
        doNothing().when(service).setUserAgent(any());
        client("0123456789abcdef0123456789abcdef");
    }

    @AfterEach
    void clearRequest()
    {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void clonedClientHeaderGeneratesIndependentTokensAndLogoutDoesNotKillOtherMachine()
    {
        LoginUser first = user(1);
        String jwt1 = service.createLoginToken(first);
        LoginUser second = user(1);
        second.getUser().setNickName("机房二号机");
        String jwt2 = service.createLoginToken(second);

        assertNotEquals(jwt1, jwt2);
        assertNotEquals(first.getToken(), second.getToken());
        assertEquals(2, cache.objectStore.keySet().stream().filter(k -> k.startsWith(CacheConstants.LOGIN_TOKEN_KEY)).count());
        assertFalse(cache.objectStore.keySet().stream().anyMatch(k -> k.startsWith("login:client:")));
        Set<Object> indexed = cache.setStore.get(CacheConstants.LOGIN_USER_TOKENS_KEY + "1");
        assertNotNull(indexed);
        assertTrue(indexed.contains(first.getToken()));
        assertTrue(indexed.contains(second.getToken()));

        // 同传机房另一台电脑退出登录，只清理自身会话，不能删除正在上课机器的会话。
        service.delLoginUser(first.getToken());

        assertNull(service.getLoginUser(jwt1));
        assertSame(second, service.getLoginUser(jwt2));
        assertFalse(indexed.contains(first.getToken()));
        assertTrue(indexed.contains(second.getToken()));
    }

    @Test
    void sameBrowserDifferentAccountsAndMissingClientStayIndependent()
    {
        String first = service.createLoginToken(user(1));
        assertNotEquals(first, service.createLoginToken(user(2)));

        client(null);
        assertNotEquals(service.createLoginToken(user(1)), service.createLoginToken(user(1)));
    }

    @Test
    void schoolRotationAlwaysCreatesNewToken()
    {
        assertNotEquals(service.createToken(user(1)), service.createToken(user(1)));
    }

    @Test
    void validateTokenConfigEnforcesRefreshThresholdBounds()
    {
        ReflectionTestUtils.setField(service, "expireTime", 120);
        ReflectionTestUtils.setField(service, "refreshThreshold", 60);
        assertDoesNotThrow(() -> service.validateTokenConfig());

        ReflectionTestUtils.setField(service, "refreshThreshold", 0);
        assertThrows(IllegalStateException.class, () -> service.validateTokenConfig());

        ReflectionTestUtils.setField(service, "refreshThreshold", 120);
        assertThrows(IllegalStateException.class, () -> service.validateTokenConfig());

        ReflectionTestUtils.setField(service, "refreshThreshold", 130);
        assertThrows(IllegalStateException.class, () -> service.validateTokenConfig());

        ReflectionTestUtils.setField(service, "expireTime", 1);
        ReflectionTestUtils.setField(service, "refreshThreshold", 1);
        assertThrows(IllegalStateException.class, () -> service.validateTokenConfig());
    }

    private void client(String id)
    {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (id != null)
        {
            request.addHeader("X-Login-Client", id);
        }
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    private LoginUser user(long id)
    {
        LoginUser user = new LoginUser();
        user.setUserId(id);
        SysUser detail = new SysUser();
        detail.setUserName("student" + id);
        user.setUser(detail);
        return user;
    }
}
