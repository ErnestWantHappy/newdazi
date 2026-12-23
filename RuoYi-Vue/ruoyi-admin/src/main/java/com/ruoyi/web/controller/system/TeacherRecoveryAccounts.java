package com.ruoyi.web.controller.system;

import com.ruoyi.common.exception.ServiceException;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class TeacherRecoveryAccounts {
    @Autowired private JdbcTemplate db;
    @Autowired private TeacherSmsCodes codes;
    @Value("${teacher.sms.enabled:false}") private boolean enabled;

    static class Account {
        long id;
        String name, password, mobile, version;
        String requireMobile() {
            if (mobile == null) throw new ServiceException("未绑定安全手机号，请联系管理员");
            return mobile;
        }
    }

    // 独立查询，避免安全号码进入用户列表、导出、登录缓存。兼任教研员仍按教师处理。
    Account account(long id, boolean lock) {
        if (!enabled) throw new ServiceException("短信服务未开启");
        List<Account> rows = db.query("select user_name,password,security_mobile,security_mobile_verified_at " +
            "from sys_user u where user_id=? and status='0' and del_flag='0' and exists " +
            "(select 1 from sys_user_role ur join sys_role r on r.role_id=ur.role_id where ur.user_id=u.user_id " +
            "and r.role_key='teacher' and r.status='0' and r.del_flag='0')" + (lock ? " for update" : ""),
            (rs, i) -> {
                Account a = new Account();
                a.id = id;
                a.name = rs.getString(1);
                a.password = rs.getString(2);
                String mobile = rs.getString(3);
                String time = rs.getString(4);
                if (time != null && valid(mobile)) a.mobile = mobile;
                a.version = codes.digest(id + ":" + a.name + ":" + a.password + ":" + mobile + ":" + time);
                return a;
            }, id);
        if (rows.isEmpty()) throw new ServiceException("当前账号不可使用教师短信服务");
        return rows.get(0);
    }

    static boolean valid(String number) {
        return number != null && number.matches("1[3-9][0-9]{9}");
    }

    public boolean isEnabled() {
        return enabled;
    }

    public String ticket(long id) {
        if (!enabled) return null;
        try {
            return codes.issue(id, account(id, false).version);
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    Account recovery(TeacherMobileController.Form form, boolean lock) {
        String[] parts = codes.lookup(form.ticket);
        Account a = account(Long.parseLong(parts[0]), lock);
        if (!a.version.equals(parts[1])) throw new ServiceException("账号信息已变更，请重新登录");
        return a;
    }
}
