package com.ruoyi.business.controller;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Collections;
import com.github.pagehelper.PageHelper;
import com.ruoyi.business.domain.dto.ResearchResourceQuery;
import com.ruoyi.business.domain.dto.ResearchTopicQuery;
import com.ruoyi.business.service.ResearchActivityService;
import com.ruoyi.common.exception.ServiceException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@ExtendWith(MockitoExtension.class)
class ResearchActivityPaginationControllerTest
{
    @Mock
    private ResearchActivityService service;

    @InjectMocks
    private ResearchActivityController controller;

    @BeforeEach
    void setUp()
    {
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
        PageHelper.clearPage();
    }

    @AfterEach
    void tearDown()
    {
        PageHelper.clearPage();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void validationFailureClearsPageHelperLocalPage()
    {
        when(service.listTopics(any(ResearchTopicQuery.class)))
                .thenThrow(new ServiceException("搜索关键词不能超过100个字符"));

        assertThrows(ServiceException.class, () -> controller.topics(new ResearchTopicQuery()));
        assertNull(PageHelper.getLocalPage());
    }

    @Test
    void postsPassSecondPageToServiceWithoutSettingThreadLocalPage()
    {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("pageNum", "2");
        request.setParameter("pageSize", "10");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        when(service.listPosts(9L, "COMMENT", 2, 10)).thenReturn(Collections.emptyList());

        controller.posts(9L, "COMMENT");

        verify(service).listPosts(9L, "COMMENT", 2, 10);
        assertNull(PageHelper.getLocalPage());
    }

    @Test
    void postsFailureDoesNotLeakPageHelperThreadLocal()
    {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("pageNum", "2");
        request.setParameter("pageSize", "10");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        when(service.listPosts(9L, "COMMENT", 2, 10))
                .thenThrow(new ServiceException("主题已隐藏"));

        assertThrows(ServiceException.class, () -> controller.posts(9L, "COMMENT"));
        assertNull(PageHelper.getLocalPage());
    }

    @Test
    void searchResourcesFailureClearsPageHelperThreadLocal()
    {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("pageNum", "2");
        request.setParameter("pageSize", "10");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        when(service.searchResources(any(ResearchResourceQuery.class)))
                .thenThrow(new ServiceException("搜索关键词不能超过100个字符"));

        assertThrows(ServiceException.class, () -> controller.searchResources(new ResearchResourceQuery()));
        assertNull(PageHelper.getLocalPage());
    }
}
