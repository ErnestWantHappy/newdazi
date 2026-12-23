package com.ruoyi.web.controller.system;

import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.core.domain.model.LoginBody;
import com.ruoyi.framework.web.service.LoginAttemptGuard;
import com.ruoyi.common.core.redis.RedisCache;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.exception.user.UserPasswordNotMatchException;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.framework.security.context.AuthenticationContextHolder;
import com.ruoyi.framework.web.service.SysPasswordService;
import com.ruoyi.framework.web.service.TokenService;
import com.ruoyi.system.service.ISysUserService;
import java.util.Arrays;
import java.util.Properties;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.util.ReflectionTestUtils.setField;

class TeacherMobileFlowTest {
    private final MockHttpServletRequest request = new MockHttpServletRequest();

    @AfterEach void clean() {
        SecurityContextHolder.clearContext();
        AuthenticationContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test void onlyTeacherMismatchMarksRequest() {
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        AuthenticationContextHolder.setContext(new UsernamePasswordAuthenticationToken("demo", "invalid"));
        SysPasswordService service = new SysPasswordService();
        setField(service, "redisCache", mock(RedisCache.class));
        setField(service, "maxRetryCount", 5);
        setField(service, "lockTime", 10);
        SysUser user = new SysUser();
        user.setUserId(11L);
        user.setPassword(SecurityUtils.encryptPassword("fixture"));
        SysRole role = new SysRole();
        user.setRoles(Arrays.asList(role));
        for (String key : Arrays.asList("student", "researcher","admin","teacher")) {
            role.setRoleKey(key);
            assertThrows(UserPasswordNotMatchException.class, () -> service.validate(user));
            assertEquals("teacher".equals(key) ? Long.valueOf(11) : null, request.getAttribute("teacherPasswordMismatch"));
        }
    }

    @Test void loginOnlyReturnsTicketForVerifiedMismatch() {
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        SysLoginController login = new SysLoginController();
        TeacherRecoveryAccounts accounts = mock(TeacherRecoveryAccounts.class);
        LoginAttemptGuard guard = mock(LoginAttemptGuard.class);
        setField(login,"teacherMobile",accounts);
        setField(login,"loginAttemptGuard",guard);
        LoginBody body = new LoginBody();
        body.setUsername("demo");
        when(guard.execute(eq("demo"),any())).thenThrow(new ServiceException("认证失败"));
        assertThrows(ServiceException.class, () -> login.login(body));
        verifyNoInteractions(accounts);
        request.setAttribute("teacherPasswordMismatch",11L);
        when(accounts.ticket(11L)).thenReturn("example");
        assertEquals("example",login.login(body).get("resetTicket"));
    }

    private void login(long id) {
        LoginUser principal = new LoginUser();
        principal.setUserId(id);
        principal.setToken("fixture-" + id);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(principal, null));
    }

    @Test void localTemporaryTablesAndIsolatedRedis() {
        String port = System.getProperty("sms.test.port");
        Assumptions.assumeTrue(port != null && Boolean.getBoolean("sms.test.local"));
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application-druid.yml"));
        Properties p = yaml.getObject();
        String k = "spring.datasource.druid.master.";
        String url = p.getProperty(k+"url");
        assertTrue(url.startsWith("jdbc:mysql://localhost:3306/xueyeceping_server_20260729?"));
        SingleConnectionDataSource source = new SingleConnectionDataSource(url,p.getProperty(k+"username"),p.getProperty(k+"password"),true);
        LettuceConnectionFactory redis = new LettuceConnectionFactory("127.0.0.1", Integer.parseInt(port));
        redis.afterPropertiesSet();
        try {
            JdbcTemplate db = new JdbcTemplate(source);
            // 仅连接内临时表，断开即自动消失，不操作实际教师数据。
            db.execute("create temporary table sys_user as select user_id,user_name,password,status,del_flag,security_mobile,security_mobile_verified_at,pwd_update_date from sys_user where 1=0");
            db.execute("create temporary table sys_user_role(user_id bigint,role_id bigint)");
            db.update("insert into sys_user(user_id,user_name,password,status,del_flag) values(?,?,?,'0','0'),(9092,'student','unused','0','0')",
                9091,"demo",SecurityUtils.encryptPassword("fixture"));
            db.execute("insert into sys_user_role values(9091,100),(9091,102),(9092,101)");
            TeacherSmsGateway gateway = mock(TeacherSmsGateway.class);
            when(gateway.send(anyString())).thenReturn("012345");
            TeacherMobileController api = new TeacherMobileController();
            TokenService tokens = mock(TokenService.class);
            ISysUserService users = mock(ISysUserService.class);
            when(users.resetUserPwd(eq(9091L),anyString())).thenAnswer(call ->
                db.update("update sys_user set password=?,pwd_update_date=now() where user_id=9091",(String)call.getArgument(1)));
            TeacherRecoveryAccounts accounts = new TeacherRecoveryAccounts();
            setField(accounts,"enabled",true);
            setField(accounts,"db",db);
            setField(api,"accounts",accounts);
            setField(api,"tokens",tokens);
            setField(api,"users",users);
            setField(api,"passwords",mock(SysPasswordService.class));
            setField(api,"db",db);
            StringRedisTemplate cache = new StringRedisTemplate(redis);
            TeacherSmsCodes codes = new TeacherSmsCodes(cache,gateway,"test");
            setField(api,"codes",codes);
            setField(accounts,"codes",codes);
            TeacherMobileController.Form f = new TeacherMobileController.Form();
            assertNull(accounts.ticket(9092));
            login(9092);
            assertThrows(ServiceException.class, () -> api.send(f,request));
            login(9091);
            f.ticket = accounts.ticket(9091);
            assertThrows(ServiceException.class, () -> api.resetSend(f,request));
            f.mobile = "13900000001";
            f.password = "fixture";
            f.code = "012345";
            api.send(f,request);
            api.bind(f);
            assertThrows(ServiceException.class, () -> api.bind(f));
            assertEquals("*******0001", api.status().get("masked"));
            assertThrows(ServiceException.class, () -> api.resetSend(f,request));
            f.ticket = accounts.ticket(9091);
            f.mobile = "13900000002";
            SecurityContextHolder.clearContext();
            assertThrows(ServiceException.class, () -> api.bind(f));
            assertThrows(ServiceException.class, () -> api.resetSend(f,request));
            cache.delete("teacher:sms:cool:" + codes.digest("13900000001"));
            api.resetSend(f,request);
            verify(gateway,times(2)).send("13900000001");
            f.password = "DemoNew1!";
            api.confirm(f);
            assertTrue(SecurityUtils.matchesPassword(f.password,db.queryForObject("select password from sys_user where user_id=9091",String.class)));
            verify(tokens).kickUserSessions(9091L,null);
            assertThrows(ServiceException.class, () -> api.confirm(f));
            login(9091);
            assertThrows(ServiceException.class, () -> api.unbind(9091L));
            login(1);
            api.unbind(9091L);
            login(9091);
            assertEquals("", api.status().get("masked"));
        } finally {
            source.destroy();
            redis.destroy();
        }
    }
}
