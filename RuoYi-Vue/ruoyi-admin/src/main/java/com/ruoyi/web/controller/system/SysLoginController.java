package com.ruoyi.web.controller.system;

import java.util.Date;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import com.ruoyi.common.constant.Constants;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.entity.SysMenu;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginBody;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.core.text.Convert;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.framework.web.domain.LoginResult;
import com.ruoyi.framework.web.service.SysLoginService;
import com.ruoyi.framework.web.service.SysPermissionService;
import com.ruoyi.framework.web.service.TokenService;
import com.ruoyi.system.service.ISysConfigService;
import com.ruoyi.system.service.ISysMenuService;

/**
 * 登录验证
 * 
 * @author ruoyi
 */
@RestController
public class SysLoginController
{
    @Autowired
    private SysLoginService loginService;
    @Autowired
    private TeacherRecoveryAccounts teacherMobile;

    @Autowired
    private com.ruoyi.framework.web.service.LoginAttemptGuard loginAttemptGuard;

    @Autowired
    private ISysMenuService menuService;

    @Autowired
    private SysPermissionService permissionService;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private ISysConfigService configService;

    /**
     * 登录方法
     * 
     * @param loginBody 登录信息
     * @return 结果
     */
    @PostMapping("/login")
    public AjaxResult login(@RequestBody LoginBody loginBody)
    {
        AjaxResult ajax = AjaxResult.success();
        LoginResult loginResult;
        try {
            loginResult = loginAttemptGuard.execute(loginBody.getUsername(), () ->
                loginService.login(loginBody.getUsername(), loginBody.getPassword(), loginBody.getCode(), loginBody.getUuid()));
        } catch (RuntimeException ex) {
            org.springframework.web.context.request.ServletRequestAttributes attrs =
                com.ruoyi.common.utils.ServletUtils.getRequestAttributes();
            Object id = attrs == null ? null : attrs.getRequest().getAttribute("teacherPasswordMismatch");
            if (id instanceof Long && teacherMobile != null) {
                String ticket = teacherMobile.ticket((Long) id);
                if (ticket != null) return AjaxResult.error("账号或密码错误").put("resetTicket", ticket);
            }
            throw ex;
        }
        ajax.put(Constants.TOKEN, loginResult.getToken());
        ajax.put("needsSchoolSelection", loginResult.isNeedsSchoolSelection());
        ajax.put("schools", loginResult.getSchools());
        return ajax;
    }

    @Autowired
    private com.ruoyi.business.mapper.BizStudentMapper bizStudentMapper;

    @Autowired
    private com.ruoyi.business.service.PasswordSecurityService passwordSecurityService;

    /**
     * 获取用户信息
     * 
     * @return 用户信息
     */
    @GetMapping("getInfo")
    public AjaxResult getInfo()
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        SysUser user = loginUser.getUser();
        // 角色集合
        Set<String> roles = permissionService.getRolePermission(user);
        
        // 前端路由兼容：biz_student 存在则补充 student 角色（后端接口鉴权见 StudentSecurityService）
        com.ruoyi.business.domain.BizStudent student = bizStudentMapper.selectBizStudentByUserId(user.getUserId());
        if (student != null) {
            roles.add("student");
        }
        
        // 权限集合
        Set<String> permissions = permissionService.getMenuPermission(user);
        if (!loginUser.getPermissions().equals(permissions))
        {
            loginUser.setPermissions(permissions);
            tokenService.refreshToken(loginUser);
        }
        AjaxResult ajax = AjaxResult.success();
        ajax.put("user", user);
        ajax.put("roles", roles);
        ajax.put("teacherSms", teacherMobile != null && teacherMobile.isEnabled());
        ajax.put("permissions", permissions);
        ajax.put("schools", loginUser.getManageDepts());
        ajax.put("currentDeptId", loginUser.getDeptId());
        // 学生所在行政班关闭自助改密时，前端隐藏入口，后端 updatePwd 仍会再次拒绝。
        ajax.put("passwordChangeLocked", student != null && passwordSecurityService.isClassLocked(student));
        ajax.put("isDefaultModifyPwd", initPasswordIsModify(user.getPwdUpdateDate()));
        ajax.put("isPasswordExpired", passwordIsExpiration(user.getPwdUpdateDate()));
        return ajax;
    }

    /**
     * 获取路由信息
     * 
     * @return 路由信息
     */
    @GetMapping("getRouters")
    public AjaxResult getRouters()
    {
        Long userId = SecurityUtils.getUserId();
        List<SysMenu> menus = menuService.selectMenuTreeByUserId(userId);
        return AjaxResult.success(menuService.buildMenus(menus));
    }
    
    // 检查初始密码是否提醒修改 - 强制关闭
    public boolean initPasswordIsModify(Date pwdUpdateDate)
    {
        // 强制关闭初始密码修改提醒，满足用户需求
        return false;
    }

    // 检查密码是否过期
    public boolean passwordIsExpiration(Date pwdUpdateDate)
    {
        Integer passwordValidateDays = Convert.toInt(configService.selectConfigByKey("sys.account.passwordValidateDays"));
        if (passwordValidateDays != null && passwordValidateDays > 0)
        {
            if (StringUtils.isNull(pwdUpdateDate))
            {
                // 如果从未修改过初始密码，直接提醒过期
                return true;
            }
            Date nowDate = DateUtils.getNowDate();
            return DateUtils.differentDaysByMillisecond(nowDate, pwdUpdateDate) > passwordValidateDays;
        }
        return false;
    }
}
