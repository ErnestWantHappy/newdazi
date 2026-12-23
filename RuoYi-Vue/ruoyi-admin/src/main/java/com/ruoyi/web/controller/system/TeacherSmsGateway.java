package com.ruoyi.web.controller.system;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.exception.ServiceException;
import org.springframework.stereotype.Component;
import javax.net.ssl.HttpsURLConnection;
import java.io.InputStream;
import java.net.URL;

@Component
public class TeacherSmsGateway {
    private final ObjectMapper json = new ObjectMapper();

    String send(String mobile) {
        HttpsURLConnection connection = null;
        try {
            if (!mobile.matches("1[3-9][0-9]{9}")) throw new IllegalArgumentException();
            connection = (HttpsURLConnection) new URL(
                "https://sheetapi.xsedu.net.cn/api/xkpj/hqyzm?mobiles=" + mobile).openConnection();
            connection.setConnectTimeout(3000);
            connection.setReadTimeout(6000);
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            if (connection.getResponseCode() == 200) {
                try (InputStream input = connection.getInputStream()) {
                    return parse(json.readTree(input));
                }
            }
        } catch (Exception ignored) {
            // 第三方错误可能包含完整请求地址或验证码，不记录原异常。
        } finally {
            if (connection != null) connection.disconnect();
        }
        throw new ServiceException("短信发送失败，请稍后再试");
    }

    String parse(JsonNode body) throws java.io.IOException {
        JsonNode result = body.isTextual() ? json.readTree(body.textValue()) : body;
        JsonNode reason = result.path("reason");
        if (reason.isTextual()) reason = json.readTree(reason.textValue());
        String code = result.path("yzm").textValue();
        if (!"success".equals(result.path("msg").textValue()) ||
            !"success".equals(reason.path("rspcod").textValue()) ||
            !Boolean.TRUE.equals(reason.path("success").booleanValue()) ||
            code == null || !code.matches("[0-9]{6}")) throw new IllegalArgumentException();
        return code;
    }
}
