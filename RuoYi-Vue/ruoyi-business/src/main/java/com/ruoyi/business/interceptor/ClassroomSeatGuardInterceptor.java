package com.ruoyi.business.interceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import com.ruoyi.business.domain.BizStudent;
import com.ruoyi.business.mapper.BizStudentMapper;
import com.ruoyi.business.service.ClassroomGuardService;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.framework.web.service.PermissionService;

/**
 * 学生端扩展子模块本节机位保护拦截器。
 *
 * <p>在不改动各模块 Service 构造签名与既有单测的前提下，统一拦截未授权机位的学生访问
 * Python 练习、拓展课、数据分析、物联实验、在线协作、电子教材、智能学伴、打字实时榜等接口。</p>
 */
@Component
public class ClassroomSeatGuardInterceptor implements HandlerInterceptor
{
    @Autowired private ClassroomGuardService classroomGuardService;
    @Autowired private BizStudentMapper bizStudentMapper;
    @Autowired private PermissionService permissionService;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
    {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod()))
        {
            return true;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof LoginUser))
        {
            return true;
        }
        LoginUser loginUser = (LoginUser) auth.getPrincipal();
        if (loginUser.getUser() == null || loginUser.getUser().isAdmin())
        {
            return true;
        }
        if (permissionService != null && permissionService.hasAnyRoles("admin,teacher,researcher"))
        {
            return true;
        }
        BizStudent student = bizStudentMapper.selectBizStudentByUserId(loginUser.getUserId());
        if (student == null)
        {
            return true;
        }
        String action = "GET".equalsIgnoreCase(request.getMethod()) ? "READ" : "SUBMIT";
        String resourceHint = resolveResourceHint(normalizePath(request));
        classroomGuardService.assertCurrentLessonAllowed(student, action, resourceHint);
        return true;
    }

    private String normalizePath(HttpServletRequest request)
    {
        String uri = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (uri != null && contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath))
        {
            return uri.substring(contextPath.length());
        }
        return uri;
    }

    private String resolveResourceHint(String uri)
    {
        if (uri == null) return "学生端接口";
        if (uri.startsWith("/business/python-practice/student")) return "Python练习";
        if (uri.startsWith("/business/extension/student")) return "拓展课";
        if (uri.startsWith("/business/dataLab/student")) return "数据分析实验";
        if (uri.startsWith("/business/iot/student") || uri.startsWith("/aiot-classroom/student")) return "物联实验";
        if (uri.startsWith("/business/collaboration/")) return "在线协作";
        if (uri.startsWith("/business/textbook/")) return "电子教材";
        if (uri.startsWith("/business/companion/student")) return "智能学伴";
        if (uri.startsWith("/business/student/typing-rank")) return "打字实时榜";
        if (uri.startsWith("/business/student-tool/mine")) return "学生实验工具";
        return "学生端接口";
    }
}
