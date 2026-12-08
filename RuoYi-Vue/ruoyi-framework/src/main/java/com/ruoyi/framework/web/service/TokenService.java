package com.ruoyi.framework.web.service;

import java.util.HashMap;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.TimeUnit;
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

    protected static final long MILLIS_SECOND = 1000;

    protected static final long MILLIS_MINUTE = 60 * MILLIS_SECOND;

    private static final Long MILLIS_MINUTE_TWENTY = 20 * 60 * 1000L;

    @Autowired
    private RedisCache redisCache;

    @Autowired
    private OnlinePresenceService onlinePresenceService;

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
            onlinePresenceService.forget(user);
        }
    }

    /**
     * 踢掉指定用户的全部或除当前令牌外的登录会话。
     *
     * <p>学生密码被重置后必须让旧密码建立的会话失效，否则旧标签页仍能继续作答。
     * 当前用 SCAN 逐条核对，避免维护不完整的用户会话索引；该方法只在改密等低频操作调用。</p>
     */
    public int kickUserSessions(Long userId, String exceptToken)
    {
        if (userId == null)
        {
            return 0;
        }
        Collection<String> keys = redisCache.scanKeys(CacheConstants.LOGIN_TOKEN_KEY + "*", 1000);
        int kicked = 0;
        for (String key : keys)
        {
            LoginUser user = redisCache.getCacheObject(key);
            if (user == null || !userId.equals(user.getUserId()))
            {
                continue;
            }
            if (StringUtils.isNotEmpty(exceptToken) && exceptToken.equals(user.getToken()))
            {
                continue;
            }
            redisCache.deleteObject(key);
            onlinePresenceService.forget(user);
            kicked++;
        }
        if (kicked > 0)
        {
            log.info("用户密码变更后已踢下线 {} 个旧会话，userId={}", kicked, userId);
        }
        return kicked;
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

    /** 密码已验证后，同浏览器同账号复用会话；切换学校等主动换令牌仍走createToken。 */
    public String createLoginToken(LoginUser loginUser)
    {
        String client = ServletUtils.getRequest().getHeader("X-Login-Client");
        if (client == null || !client.matches("[a-f0-9]{32}")) return createToken(loginUser);
        String key = "login:client:" + loginUser.getUserId() + ":" + client;
        String previous = redisCache.getCacheObject(key);
        LoginUser existing = previous == null ? null : redisCache.getCacheObject(getTokenKey(previous));
        String uuid = existing != null && loginUser.getUserId().equals(existing.getUserId())
                ? previous : IdUtils.fastUUID();
        String signed = saveToken(loginUser, uuid);
        redisCache.setCacheObject(key, uuid, expireTime, TimeUnit.MINUTES);
        return signed;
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
     * 验证令牌有效期，相差不足20分钟，自动刷新缓存
     * 
     * @param loginUser 登录信息
     * @return 令牌
     */
    public void verifyToken(LoginUser loginUser)
    {
        onlinePresenceService.touch(loginUser);
        long expireTime = loginUser.getExpireTime();
        long currentTime = System.currentTimeMillis();
        if (expireTime - currentTime <= MILLIS_MINUTE_TWENTY)
        {
            refreshToken(loginUser);
        }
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
        // 根据uuid将loginUser缓存
        String userKey = getTokenKey(loginUser.getToken());
        redisCache.setCacheObject(userKey, loginUser, expireTime, TimeUnit.MINUTES);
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
}
