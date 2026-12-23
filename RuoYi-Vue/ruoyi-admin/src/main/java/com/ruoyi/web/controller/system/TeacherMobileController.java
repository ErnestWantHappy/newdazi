package com.ruoyi.web.controller.system;

import com.ruoyi.common.annotation.Anonymous;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.framework.web.service.SysPasswordService;
import com.ruoyi.framework.web.service.TokenService;
import com.ruoyi.system.service.ISysUserService;
import com.ruoyi.common.utils.ip.IpUtils;
import com.ruoyi.web.controller.system.TeacherRecoveryAccounts.Account;
import javax.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/teacher/security")
public class TeacherMobileController {
    private static final Logger LOG = LoggerFactory.getLogger(TeacherMobileController.class);
    @Autowired private JdbcTemplate db;
    @Autowired private TeacherSmsCodes codes;
    @Autowired private TokenService tokens;
    @Autowired private SysPasswordService passwords;
    @Autowired private ISysUserService users;
    @Autowired private TeacherRecoveryAccounts accounts;

    public static class Form {
        public String ticket, mobile, password, code, oldCode;
        public boolean old;
    }

    private AjaxResult info(Account a) {
        AjaxResult result = AjaxResult.success();
        result.put("enabled", true);
        result.put("masked", a.mobile == null ? "" : "*******" + a.mobile.substring(7));
        return result;
    }

    @GetMapping("/status")
    public AjaxResult status() {
        if (!accounts.isEnabled()) return AjaxResult.success().put("enabled", false);
        return info(accounts.account(SecurityUtils.getUserId(), false));
    }

    @Anonymous
    @PostMapping("/reset/info")
    public AjaxResult resetInfo(@RequestBody Form form) {
        return info(accounts.recovery(form, false));
    }

    @Anonymous
    @PostMapping("/reset/send")
    public AjaxResult resetSend(@RequestBody Form form, HttpServletRequest request) {
        Account a = accounts.recovery(form, false);
        codes.send(a.id, "reset", form.ticket, a.requireMobile(), IpUtils.getIpAddr(request));
        return AjaxResult.success();
    }

    @Anonymous
    @Transactional
    @PostMapping("/reset/confirm")
    public AjaxResult confirm(@RequestBody Form form) {
        Account a = accounts.recovery(form, true);
        if (form.password == null || !form.password.matches("(?=.*[a-z])(?=.*[A-Z])(?=.*[0-9])(?=.*[^A-Za-z0-9]).{6,20}"))
            throw new ServiceException("密码须为6至20位，包含大小写字母、数字和特殊字符");
        codes.verify(a.id, "reset", form.ticket, a.requireMobile(), form.code, null, null);
        if (SecurityUtils.matchesPassword(form.password, a.password))
            throw new ServiceException("新密码不能与原密码相同，请重新获取验证码");
        if (users.resetUserPwd(a.id, SecurityUtils.encryptPassword(form.password)) != 1)
            throw new ServiceException("密码未更新，请重新获取验证码");
        passwords.clearLoginRecordCache(a.name);
        tokens.kickUserSessions(a.id, null);
        LOG.info("教师短信重置密码 userId={}", a.id);
        return AjaxResult.success();
    }

    private String bindingContext(Account a, Form form) {
        if (!TeacherRecoveryAccounts.valid(form.mobile) || form.mobile.equals(a.mobile)) throw new ServiceException("请填写有效的新手机长号");
        return codes.digest(a.version + ":" + SecurityUtils.getLoginUser().getToken() + ":" + form.mobile);
    }

    @PostMapping("/send")
    public AjaxResult send(@RequestBody Form form, HttpServletRequest request) {
        Account a = accounts.account(SecurityUtils.getUserId(), false);
        String context = bindingContext(a, form);
        codes.limit("confirm:" + a.id, 10, 900);
        if (form.password == null || !SecurityUtils.matchesPassword(form.password, a.password))
            throw new ServiceException("当前密码不正确");
        codes.send(a.id, form.old ? "old" : "bind", context,
            form.old ? a.requireMobile() : form.mobile, IpUtils.getIpAddr(request));
        return AjaxResult.success();
    }

    @Transactional
    @PostMapping("/bind")
    public AjaxResult bind(@RequestBody Form form) {
        Account a = accounts.account(SecurityUtils.getUserId(), true);
        codes.verify(a.id, "bind", bindingContext(a, form), form.mobile, form.code, a.mobile, form.oldCode);
        try {
            db.update("update sys_user set security_mobile=?,security_mobile_verified_at=now() where user_id=?", form.mobile, a.id);
        } catch (DuplicateKeyException e) {
            throw new ServiceException("该号码已绑定其他账号，请联系管理员");
        }
        LOG.info("教师安全手机号绑定 userId={} change={}", a.id, a.mobile != null);
        return AjaxResult.success();
    }

    @PreAuthorize("@ss.hasPermi('system:user:resetPwd')")
    @Transactional
    @DeleteMapping("/binding/{id}")
    public AjaxResult unbind(@PathVariable("id") Long id) {
        if (!SecurityUtils.isAdmin(SecurityUtils.getUserId())) throw new ServiceException("仅平台管理员可解绑");
        users.checkUserDataScope(id);
        accounts.account(id, true).requireMobile();
        db.update("update sys_user set security_mobile=null,security_mobile_verified_at=null where user_id=?", id);
        LOG.info("管理员解除教师安全手机号 operator={} userId={}", SecurityUtils.getUserId(), id);
        return AjaxResult.success();
    }
}
