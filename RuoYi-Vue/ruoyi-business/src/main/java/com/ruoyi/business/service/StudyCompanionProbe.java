package com.ruoyi.business.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URI;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.exception.ServiceException;
import org.springframework.stereotype.Component;

@Component
public class StudyCompanionProbe
{
    private static final int TIMEOUT_MS = 800;
    private static final int MAX_RESPONSE_BYTES = 16 * 1024;

    private final ObjectMapper objectMapper;
    private final Map<URI, Long> healthyUntil = new ConcurrentHashMap<>();

    public StudyCompanionProbe(ObjectMapper objectMapper)
    {
        this.objectMapper = objectMapper;
    }

    public void requireHealthy(URI origin)
    {
        Long expiry = healthyUntil.get(origin);
        if (expiry != null && expiry - System.nanoTime() > 0)
        {
            return;
        }
        read(resolveRelative(origin, "api/health"));
        healthyUntil.put(origin, System.nanoTime() + TimeUnit.SECONDS.toNanos(15));
    }

    /** 上课占用状态只在点击时读取，每次取现场值，避免拿缓存判断能否开课。 */
    public JsonNode activeSession(URI origin)
    {
        JsonNode active = read(resolveRelative(origin, "api/teach-session")).get("active");
        if (active == null || (!active.isNull() && !active.isObject()))
        {
            throw unavailable();
        }
        return active;
    }

    private JsonNode read(URI uri)
    {
        HttpURLConnection connection = null;
        try
        {
            connection = (HttpURLConnection) uri.toURL().openConnection(Proxy.NO_PROXY);
            connection.setConnectTimeout(TIMEOUT_MS);
            connection.setReadTimeout(TIMEOUT_MS);
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK)
            {
                throw unavailable();
            }
            try (InputStream input = connection.getInputStream())
            {
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(TIMEOUT_MS);
                byte[] buffer = new byte[1024];
                int count;
                while ((count = input.read(buffer)) != -1)
                {
                    if (body.size() + count > MAX_RESPONSE_BYTES || System.nanoTime() - deadline >= 0)
                    {
                        throw unavailable();
                    }
                    body.write(buffer, 0, count);
                }
                JsonNode payload = objectMapper.readTree(body.toByteArray());
                if (payload == null || !payload.path("ok").asBoolean(false))
                {
                    throw unavailable();
                }
                return payload;
            }
        }
        catch (IOException e)
        {
            throw unavailable();
        }
        finally
        {
            if (connection != null) connection.disconnect();
        }
    }

    static URI resolveRelative(URI base, String path)
    {
        String raw = base.toString();
        URI normalized = raw.endsWith("/") ? base : URI.create(raw + "/");
        return normalized.resolve(path);
    }

    private ServiceException unavailable()
    {
        return new ServiceException("智能学伴暂不可用，请继续使用平台原有课堂功能");
    }
}
