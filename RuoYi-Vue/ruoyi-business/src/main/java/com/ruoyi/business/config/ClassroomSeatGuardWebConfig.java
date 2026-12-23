package com.ruoyi.business.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import com.ruoyi.business.interceptor.ClassroomSeatGuardInterceptor;

/** 注册学生子模块机位保护拦截路径；明确放行区域抽测、机位助手、换机申请与登录态上下文。 */
@Configuration
public class ClassroomSeatGuardWebConfig implements WebMvcConfigurer
{
    @Autowired
    private ClassroomSeatGuardInterceptor classroomSeatGuardInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry)
    {
        registry.addInterceptor(classroomSeatGuardInterceptor).addPathPatterns(
                "/business/python-practice/student/**",
                "/business/extension/student/space",
                "/business/extension/student/home",
                "/business/dataLab/student/**",
                "/business/iot/student/**",
                "/aiot-classroom/student/**",
                "/business/collaboration/student/**",
                "/business/collaboration/room/*/session",
                "/business/collaboration/room/*/roster",
                "/business/textbook/**",
                "/business/companion/student",
                "/business/student/typing-rank/**",
                "/business/student-tool/mine"
        );
    }
}
