package com.ruoyi.web.controller.system;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.exception.ServiceException;
import org.junit.jupiter.api.Test;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TeacherSmsTest {
    private final ObjectMapper json = new ObjectMapper();
    private final TeacherSmsGateway gateway = new TeacherSmsGateway();

    @Test void parsesNestedResponseAndPreservesZeros() throws Exception {
        String reason = json.writeValueAsString(json.createObjectNode().put("success", true).put("rspcod", "success"));
        String result = json.writeValueAsString(json.createObjectNode().put("msg", "success").put("yzm", "012345").put("reason", reason));
        assertEquals("012345", gateway.parse(json.readTree(json.writeValueAsString(result))));
        assertThrows(IllegalArgumentException.class, () -> gateway.parse(json.readTree(result.replace("012345","123"))));
        assertThrows(IllegalArgumentException.class, () -> gateway.parse(json.readTree(result.replace("true","false"))));
    }

    @Test void disabledDoesNotQueryNewColumns() {
        TeacherMobileController controller = new TeacherMobileController();
        TeacherRecoveryAccounts accounts = new TeacherRecoveryAccounts();
        org.springframework.test.util.ReflectionTestUtils.setField(controller,"accounts",accounts);
        assertNull(accounts.ticket(9));
        assertEquals(false, controller.status().get("enabled"));
    }

    @Test void invalidTicketsRejectedBeforeDb() {
        TeacherSmsCodes codes = new TeacherSmsCodes(mock(StringRedisTemplate.class), gateway, "test");
        assertThrows(ServiceException.class, () -> codes.lookup("invalid"));
        assertNotEquals(codes.digest("reset"), codes.digest("bind"));
    }

    @Test void isolatedRedisChecks() {
        String port = System.getProperty("sms.test.port");
        org.junit.jupiter.api.Assumptions.assumeTrue(port != null);
        LettuceConnectionFactory factory = new LettuceConnectionFactory("127.0.0.1", Integer.parseInt(port));
        factory.afterPropertiesSet();
        try {
            TeacherSmsGateway fake = mock(TeacherSmsGateway.class);
            when(fake.send(anyString())).thenReturn("012345");
            TeacherSmsCodes codes = new TeacherSmsCodes(new StringRedisTemplate(factory), fake, "test");
            String ticket = codes.issue(23, "v");
            assertArrayEquals(new String[]{"23","v"}, codes.lookup(ticket));
            codes.send(23,"reset",ticket,"test","ip");
            assertThrows(ServiceException.class, () -> codes.send(23,"reset",ticket,"test","ip"));
            assertThrows(ServiceException.class, () -> codes.verify(23,"reset","other","test","012345",null,null));
            codes.verify(23,"reset",ticket,"test","012345",null,null);
            assertThrows(ServiceException.class, () -> codes.verify(23,"reset",ticket,"test","012345",null,null));
            codes.send(24,"bind","session","new","ip");
            codes.send(24,"old","session","old","ip");
            assertThrows(ServiceException.class, () -> codes.verify(24,"bind","session","new","012345","old","bad"));
            codes.verify(24,"bind","session","new","012345","old","012345");
            codes.send(25,"reset","ticket","limit","ip");
            for (int i=0; i<5; i++)
                assertThrows(ServiceException.class, () -> codes.verify(25,"reset","ticket","limit","bad",null,null));
            assertThrows(ServiceException.class, () -> codes.verify(25,"reset","ticket","limit","012345",null,null));
        } finally {
            factory.destroy();
        }
    }
}
