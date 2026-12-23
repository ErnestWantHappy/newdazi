package com.ruoyi.web.controller.system;

import com.ruoyi.common.exception.ServiceException;
import java.util.*;
import java.util.concurrent.TimeUnit;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import static java.nio.charset.StandardCharsets.UTF_8;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

@Component
public class TeacherSmsCodes {
    private static final String P = "teacher:sms:";
    private static final DefaultRedisScript<Long> LIMIT = new DefaultRedisScript<>(
        "local n=redis.call('incr',KEYS[1]); if n==1 then redis.call('expire',KEYS[1],ARGV[1]) end; return n", Long.class);
    // 换号时两个验证码一起核对和消费，重发不清空错误计数。
    private static final DefaultRedisScript<Long> VERIFY = new DefaultRedisScript<>(
        "if tonumber(redis.call('get',KEYS[1]) or 0)>=5 then return 0 end; " +
        "for i=2,#KEYS do if redis.call('get',KEYS[i])~=ARGV[i-1] then " +
        "redis.call('incr',KEYS[1]); redis.call('expire',KEYS[1],900); return 0 end end; " +
        "for i=1,#KEYS do redis.call('del',KEYS[i]) end; return 1", Long.class);
    private final StringRedisTemplate cache;
    private final TeacherSmsGateway gateway;
    private final byte[] secret;

    TeacherSmsCodes(StringRedisTemplate cache, TeacherSmsGateway gateway, @Value("${token.secret}") String secret) {
        this.cache = cache;
        this.gateway = gateway;
        this.secret = secret.getBytes(UTF_8);
    }

    String digest(String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal((P + value).getBytes(UTF_8)));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException();
        }
    }

    String issue(long id, String version) {
        String ticket = UUID.randomUUID().toString();
        cache.opsForValue().set(P + "ticket:" + ticket, id + ":" + version, 600, TimeUnit.SECONDS);
        return ticket;
    }

    String[] lookup(String ticket) {
        if (ticket != null && ticket.matches("[a-f0-9-]{36}")) {
            String value = cache.opsForValue().get(P + "ticket:" + ticket);
            if (value != null) return value.split(":", 2);
        }
        throw new ServiceException("找回凭证已失效，请重新登录");
    }

    void limit(String key, int maximum, int seconds) {
        Long n = cache.execute(LIMIT, Collections.singletonList(P + key), String.valueOf(seconds));
        if (n == null || n > maximum) throw new ServiceException("操作频繁，请稍后再试");
    }

    void send(long id, String purpose, String context, String number, String ip) {
        String phone = digest(number);
        String fails = cache.opsForValue().get(P + "fails:" + id);
        if (fails != null && Integer.parseInt(fails) >= 5) throw invalid();
        limit("ip:" + digest(ip), 100, 3600);
        limit("cool:" + phone, 1, 60);
        limit("cool:" + purpose + id, 1, 60);
        limit("hour:" + phone, 5, 3600);
        limit("daily:" + phone, 10, 86400);
        limit("user:" + id, 10, 86400);
        limit("total", 1500, 86400);
        String key = P + purpose + id;
        cache.delete(key);
        String code = gateway.send(number);
        cache.opsForValue().set(key, digest(context + ":" + number + ":" + code), 300, TimeUnit.SECONDS);
    }

    void verify(long id, String purpose, String context, String number, String code, String old, String oldCode) {
        String fails = P + "fails:" + id;
        String key = P + purpose + id;
        String hash = digest(context + ":" + number + ":" + code);
        Long ok = old == null
            ? cache.execute(VERIFY, Arrays.asList(fails, key), hash)
            : cache.execute(VERIFY, Arrays.asList(fails, key, P + "old" + id), hash,
                digest(context + ":" + old + ":" + oldCode));
        if (!Long.valueOf(1).equals(ok)) throw invalid();
    }

    private ServiceException invalid() {
        return new ServiceException("验证码错误或已过期，连续错误5次需等待15分钟");
    }
}
