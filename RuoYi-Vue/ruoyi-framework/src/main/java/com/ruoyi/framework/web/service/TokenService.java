package com.ruoyi.framework.web.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import javax.annotation.PostConstruct;
import javax.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import com.ruoyi.common.constant.CacheConstants;
import com.ruoyi.common.constant.Constants;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.core.redis.RedisCache;
import com.ruoyi.common.utils.ServletUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.common.utils.ip.AddressUtils;
import com.ruoyi.common.utils.ip.IpUtils;
import com.ruoyi.common.utils.uuid.IdUtils;
import eu.bitwalker.useragentutils.UserAgent;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;

/**
 * token验证处理
 * 
 * @author ruoyi
 */
@Component
public class TokenService
{
    private static final Logger log = LoggerFactory.getLogger(TokenService.class);

    // 令牌自定义标识
    @Value("${token.header}")
    private String header;

    // 令牌秘钥
    @Value("${token.secret}")
    private String secret;

    // 令牌有效期（默认30分钟）
    @Value("${token.expireTime}")
    private int expireTime;

    // 令牌滑动续期阈值（分钟），剩余时间低于该值时触发续期
    @Value("${token.refreshThreshold:60}")
    private int refreshThreshold = 60;

    protected static final long MILLIS_SECOND = 1000;

    protected static final long MILLIS_MINUTE = 60 * MILLIS_SECOND;

    // 同一令牌并发续期抑制租约时长（秒），避免并发请求同时重复写 Redis
    private static final long REFRESH_LOCK_SECONDS = 60L;

    @Autowired
    private RedisCache redisCache;

    @Autowired
    private OnlinePresenceService onlinePresenceService;

    // 进程启动时间戳：升级后一个令牌有效期窗口内仍做单次 SCAN 兜底，过渡期后全走用户索引 O(1) 踢出。
    private long startupTimeMs = System.currentTimeMillis();

    @PostConstruct
    public void validateTokenConfig()
    {
        if (expireTime < 2)
        {
            throw new IllegalStateException("token.expireTime 必须大于等于 2 分钟，当前值：" + expireTime);
        }
        if (refreshThreshold < 1 || refreshThreshold >= expireTime)
        {
            throw new IllegalStateException(
                    "token.refreshThreshold 必须满足 1 <= refreshThreshold < expireTime，当前值：refreshThreshold="
                            + refreshThreshold + ", expireTime=" + expireTime);
        }
    }

    /**
     * 获取用户身份信息
     * 
     * @return 用户信息
     */
    public LoginUser getLoginUser(HttpServletRequest request)
    {
        // 获取请求携带的令牌
        String token = getToken(request);
        return getLoginUser(token);
    }

    /**
     * WebSocket 握手无法设置自定义请求头，因此允许使用已提取的 Cookie 令牌完成同一套校验。
     */
    public LoginUser getLoginUser(String token)
    {
        if (StringUtils.isNotEmpty(token))
        {
            Claims claims;
            try
            {
                claims = parseToken(token);
            }
            catch (JwtException | IllegalArgumentException e)
            {
                // 无效令牌按未登录处理，日志不记录可能携带令牌的异常原文。
                return null;
            }
            Object uuid = claims.get(Constants.LOGIN_USER_KEY);
            if (!(uuid instanceof String) || StringUtils.isEmpty((String) uuid)) return null;
            // 缓存故障必须向上报告，不能伪装为会话不存在。
            return redisCache.getCacheObject(getTokenKey((String) uuid));
        }
        return null;
    }

    /**
     * 设置用户身份信息
     */
    public void setLoginUser(LoginUser loginUser)
    {
        if (StringUtils.isNotNull(loginUser) && StringUtils.isNotEmpty(loginUser.getToken()))
        {
            refreshToken(loginUser);
        }
    }

    /**
     * 删除用户身份信息
     */
    public void delLoginUser(String token)
    {
        if (StringUtils.isNotEmpty(token))
        {
            String userKey = getTokenKey(token);
            LoginUser user = redisCache.getCacheObject(userKey);
            redisCache.deleteObject(userKey);
            if (user != null && user.getUserId() != null)
            {
                redisCache.removeCacheSetValue(getUserTokensKey(user.getUserId()), token);
            }
            forgetPresence(user);
        }
    }

    /**
     * 踢掉指定用户的全部或除当前令牌外的登录会话。
     *
     * <p>优先通过用户会话二级索引（Set）按 O(1) 精确踢出；仅在进程刚重启的会话有效期窗口内
     * 执行一次全库 SCAN 兜底（清理升级前尚未写入索引的旧会话），兼顾性能与平滑升级。</p>
     */
    public int kickUserSessions(Long userId, String exceptToken)
    {
        if (userId == null)
        {
            return 0;
        }
        Map<Long, String> exceptTokens = StringUtils.isNotEmpty(exceptToken)
                ? Collections.singletonMap(userId, exceptToken)
                : Collections.emptyMap();
        return kickUsersSessions(Collections.singletonList(userId), exceptTokens);
    }

    /**
     * 批量踢掉多名用户的全部登录会话，避免班级批量重置密码时重复全库 SCAN Redis。
     */
    public int kickUsersSessions(Collection<Long> userIds)
    {
        return kickUsersSessions(userIds, Collections.emptyMap());
    }

    /**
     * 批量踢掉多名用户的登录会话（支持按用户保留指定令牌）。
     */
    public int kickUsersSessions(Collection<Long> userIds, Map<Long, String> exceptTokens)
    {
        if (userIds == null || userIds.isEmpty())
        {
            return 0;
        }
        Set<Long> targets = new LinkedHashSet<>();
        for (Long userId : userIds)
        {
            if (userId != null)
            {
                targets.add(userId);
            }
        }
        if (targets.isEmpty())
        {
            return 0;
        }

        int kicked = 0;
        for (Long targetUserId : targets)
        {
            String exceptToken = exceptTokens == null ? null : exceptTokens.get(targetUserId);
            kicked += kickFromUserIndex(targetUserId, exceptToken);
        }

        if (isIndexWarmupActive())
        {
            kicked += kickFromScanFallback(targets, exceptTokens);
        }

        if (kicked > 0)
        {
            if (targets.size() == 1)
            {
                log.info("用户密码变更后已踢下线 {} 个旧会话，userId={}", kicked, targets.iterator().next());
            }
            else
            {
                log.info("批量密码变更后已踢下线 {} 个旧会话，targetUserCount={}", kicked, targets.size());
            }
        }
        return kicked;
    }

    private int kickFromUserIndex(Long targetUserId, String exceptToken)
    {
        String userTokensKey = getUserTokensKey(targetUserId);
        Set<Object> indexedTokens = redisCache.getCacheSet(userTokensKey);
        if (indexedTokens == null || indexedTokens.isEmpty())
        {
            return 0;
        }
        int kicked = 0;
        List<Object> tokensToRemove = new ArrayList<>();
        for (Object rawToken : indexedTokens)
        {
            if (rawToken == null)
            {
                continue;
            }
            String token = String.valueOf(rawToken);
            if (StringUtils.isEmpty(token))
            {
                tokensToRemove.add(rawToken);
                continue;
            }
            if (StringUtils.isNotEmpty(exceptToken) && exceptToken.equals(token))
            {
                continue;
            }
            String tokenKey = getTokenKey(token);
            LoginUser user = redisCache.getCacheObject(tokenKey);
            if (user != null && targetUserId.equals(user.getUserId()))
            {
                redisCache.deleteObject(tokenKey);
                forgetPresence(user);
                kicked++;
            }
            // 已过期或被踢出的令牌一并移出索引 Set；不直接删除整个 Set，避免误伤并发新登录会话。
            tokensToRemove.add(rawToken);
        }
        if (!tokensToRemove.isEmpty())
        {
            redisCache.removeCacheSetValue(userTokensKey, tokensToRemove.toArray());
        }
        return kicked;
    }

    private int kickFromScanFallback(Set<Long> targets, Map<Long, String> exceptTokens)
    {
        Collection<String> keys = redisCache.scanKeys(CacheConstants.LOGIN_TOKEN_KEY + "*", 1000);
        if (keys == null || keys.isEmpty())
        {
            return 0;
        }
        int kicked = 0;
        for (String key : keys)
        {
            LoginUser user = redisCache.getCacheObject(key);
            if (user == null || user.getUserId() == null || !targets.contains(user.getUserId()))
            {
                continue;
            }
            String exceptToken = exceptTokens == null ? null : exceptTokens.get(user.getUserId());
            if (StringUtils.isNotEmpty(exceptToken) && exceptToken.equals(user.getToken()))
            {
                continue;
            }
            redisCache.deleteObject(key);
            if (StringUtils.isNotEmpty(user.getToken()))
            {
                redisCache.removeCacheSetValue(getUserTokensKey(user.getUserId()), user.getToken());
            }
            forgetPresence(user);
            kicked++;
        }
        return kicked;
    }

    private boolean isIndexWarmupActive()
    {
        long warmupMillis = (Math.max(expireTime, 1) + 5L) * MILLIS_MINUTE;
        return System.currentTimeMillis() - startupTimeMs < warmupMillis;
    }

    private void indexUserToken(Long userId, String token)
    {
        if (userId == null || StringUtils.isEmpty(token))
        {
            return;
        }
        String userTokensKey = getUserTokensKey(userId);
        redisCache.addCacheSetValue(userTokensKey, token);
        redisCache.expire(userTokensKey, Math.max(expireTime, 1) + 5L, TimeUnit.MINUTES);
    }

    private void forgetPresence(LoginUser user)
    {
        if (onlinePresenceService != null && user != null)
        {
            onlinePresenceService.forget(user);
        }
    }

    /**
     * 创建令牌
     * 
     * @param loginUser 用户信息
     * @return 令牌
     */
    public String createToken(LoginUser loginUser)
    {
        String token = IdUtils.fastUUID();
        return saveToken(loginUser, token);
    }

    /** 每次通过密码认证都分配独立会话令牌，避免机房同传共享客户端号导致跨机退出误杀；防连点由 LoginAttemptGuard 负责，强退/重置密码由 login_user_tokens 二级索引全量踢出。 */
    public String createLoginToken(LoginUser loginUser)
    {
        return createToken(loginUser);
    }

    private String saveToken(LoginUser loginUser, String token)
    {
        loginUser.setToken(token);
        setUserAgent(loginUser);
        refreshToken(loginUser);

        Map<String, Object> claims = new HashMap<>();
        claims.put(Constants.LOGIN_USER_KEY, token);
        claims.put(Constants.JWT_USERNAME, loginUser.getUsername());
        return createToken(claims);
    }

    /**
     * 验证令牌有效期，剩余有效期低于阈值时通过 Redis 短租约抑制并发后刷新缓存
     * 
     * @param loginUser 登录信息
     */
    public void verifyToken(LoginUser loginUser)
    {
        if (onlinePresenceService != null)
        {
            onlinePresenceService.touch(loginUser);
        }
        long tokenExpireTime = loginUser.getExpireTime();
        long currentTime = System.currentTimeMillis();
        if (tokenExpireTime - currentTime <= getRefreshThresholdMillis()
                && StringUtils.isNotEmpty(loginUser.getToken()))
        {
            // 仅由抢到短租约的请求负责续期，避免课堂高并发请求反复写 Redis；续期异常不中断本次请求。
            try
            {
                Boolean acquired = redisCache.setCacheObjectIfAbsent(
                        getRefreshLockKey(loginUser.getToken()), "1", REFRESH_LOCK_SECONDS, TimeUnit.SECONDS);
                if (Boolean.TRUE.equals(acquired))
                {
                    refreshToken(loginUser);
                }
            }
            catch (RuntimeException e)
            {
                log.warn("令牌滑动续期失败，userId={}，异常类型={}", loginUser.getUserId(), e.getClass().getSimpleName());
            }
        }
    }

    private long getRefreshThresholdMillis()
    {
        int thresholdMinutes = (refreshThreshold >= 1 && refreshThreshold < expireTime)
                ? refreshThreshold
                : Math.max(1, Math.min(expireTime - 1, expireTime / 2));
        return thresholdMinutes * MILLIS_MINUTE;
    }

    /**
     * 刷新令牌有效期
     * 
     * @param loginUser 登录信息
     */
    public void refreshToken(LoginUser loginUser)
    {
        loginUser.setLoginTime(System.currentTimeMillis());
        loginUser.setExpireTime(loginUser.getLoginTime() + expireTime * MILLIS_MINUTE);
        // 根据uuid将loginUser缓存，并同步写入用户会话二级索引
        String userKey = getTokenKey(loginUser.getToken());
        redisCache.setCacheObject(userKey, loginUser, expireTime, TimeUnit.MINUTES);
        indexUserToken(loginUser.getUserId(), loginUser.getToken());
    }

    /**
     * 设置用户代理信息
     * 
     * @param loginUser 登录信息
     */
    public void setUserAgent(LoginUser loginUser)
    {
        UserAgent userAgent = UserAgent.parseUserAgentString(ServletUtils.getRequest().getHeader("User-Agent"));
        String ip = IpUtils.getIpAddr();
        loginUser.setIpaddr(ip);
        loginUser.setLoginLocation(AddressUtils.getRealAddressByIP(ip));
        loginUser.setBrowser(userAgent.getBrowser().getName());
        loginUser.setOs(userAgent.getOperatingSystem().getName());
    }

    /**
     * 从数据声明生成令牌
     *
     * @param claims 数据声明
     * @return 令牌
     */
    private String createToken(Map<String, Object> claims)
    {
        String token = Jwts.builder()
                .setClaims(claims)
                .signWith(SignatureAlgorithm.HS512, secret).compact();
        return token;
    }

    /**
     * 从令牌中获取数据声明
     *
     * @param token 令牌
     * @return 数据声明
     */
    private Claims parseToken(String token)
    {
        return Jwts.parser()
                .setSigningKey(secret)
                .parseClaimsJws(token)
                .getBody();
    }

    /**
     * 从令牌中获取用户名
     *
     * @param token 令牌
     * @return 用户名
     */
    public String getUsernameFromToken(String token)
    {
        Claims claims = parseToken(token);
        return claims.getSubject();
    }

    /**
     * 获取请求token
     *
     * @param request
     * @return token
     */
    private String getToken(HttpServletRequest request)
    {
        String token = request.getHeader(header);
        if (StringUtils.isNotEmpty(token) && token.startsWith(Constants.TOKEN_PREFIX))
        {
            token = token.replace(Constants.TOKEN_PREFIX, "");
        }
        return token;
    }

    private String getTokenKey(String uuid)
    {
        return CacheConstants.LOGIN_TOKEN_KEY + uuid;
    }

    private String getUserTokensKey(Long userId)
    {
        return CacheConstants.LOGIN_USER_TOKENS_KEY + userId;
    }

    private String getRefreshLockKey(String uuid)
    {
        return CacheConstants.LOGIN_TOKEN_REFRESH_LOCK_KEY + uuid;
    }
}
