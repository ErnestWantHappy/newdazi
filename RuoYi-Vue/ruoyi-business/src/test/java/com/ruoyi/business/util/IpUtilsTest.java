package com.ruoyi.business.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import com.ruoyi.common.utils.ip.IpUtils;

/** 只有后端直连本机代理时才信任转发头，机房学生不能伪造来源 IP。 */
class IpUtilsTest
{
    @Test
    void directStudentRequestIgnoresForwardedHeader()
    {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.52.3.77");
        request.addHeader("X-Forwarded-For", "203.0.113.9");
        request.addHeader("X-Real-IP", "203.0.113.9");

        assertFalse(IpUtils.isTrustedProxy(request));
        assertEquals("10.52.3.77", IpUtils.getIpAddr(request));
    }

    @Test
    void loopbackProxyUsesNginxRealIp()
    {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("127.0.0.1");
        request.addHeader("X-Real-IP", "10.52.3.50");

        assertTrue(IpUtils.isTrustedProxy(request));
        assertEquals("10.52.3.50", IpUtils.getIpAddr(request));
    }

    @Test
    void loopbackProxyTakesFirstNonUnknownForwardedIp()
    {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("127.0.0.1");
        request.addHeader("X-Forwarded-For", "unknown, 10.52.3.88, 127.0.0.1");

        assertEquals("10.52.3.88", IpUtils.getIpAddr(request));
    }
}
