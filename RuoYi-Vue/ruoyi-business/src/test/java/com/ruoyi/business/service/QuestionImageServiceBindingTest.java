package com.ruoyi.business.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import com.ruoyi.business.domain.BizQuestion;
import com.ruoyi.business.mapper.BizQuestionMapper;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;

class QuestionImageServiceBindingTest
{
    private QuestionImageService service;
    private QuestionMediaStore store;
    private JdbcTemplate jdbc;
    private BizQuestionMapper questions;

    @BeforeEach
    void setUp()
    {
        service = new QuestionImageService();
        jdbc = mock(JdbcTemplate.class);
        store = new QuestionMediaStore(jdbc);
        questions = mock(BizQuestionMapper.class);
        ReflectionTestUtils.setField(service, "store", store);
        ReflectionTestUtils.setField(service, "questions", questions);
    }

    @AfterEach
    void tearDown()
    {
        SecurityContextHolder.clearContext();
    }

    @Test
    void historicalClassTeacherAndStudentCanReadRemovedTemplateImageViaBinding()
    {
        SysUser teacher = new SysUser();
        teacher.setUserId(20L);
        teacher.setDeptId(139L);
        teacher.setUserName("t20");
        SysRole role = new SysRole();
        role.setRoleKey("teacher");
        teacher.setRoles(Collections.singletonList(role));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        new LoginUser(20L, 139L, teacher, Collections.emptySet()),
                        null, Collections.emptyList()));

        Map<String, Object> image = new HashMap<>();
        image.put("image_id", 700L);
        image.put("state", "RETAINED");
        image.put("uploader_id", 99L);
        when(jdbc.queryForList(eq("select * from biz_question_image where image_id=?"), eq(700L)))
                .thenReturn(Collections.singletonList(image));

        BizQuestion q = new BizQuestion();
        q.setQuestionId(50L);
        q.setCreatorId(99L);
        q.setMediaJson("{\"schemaVersion\":1,\"stem\":[\"700\"]}");
        when(questions.selectBizQuestionByQuestionId(50L)).thenReturn(q);

        when(jdbc.queryForObject(anyString(), eq(Long.class), org.mockito.ArgumentMatchers.<Object[]>any()))
                .thenReturn(1L)   // inTemplateOrBinding -> true
                .thenReturn(0L)   // creator check -> false
                .thenReturn(1L);  // inAssignedOrHistoryClass -> true

        Map<String, Object> result = service.readable(700L, 50L, 236L, null, null);
        assertEquals(700L, result.get("image_id"));

        when(jdbc.queryForObject(anyString(), eq(Long.class), org.mockito.ArgumentMatchers.<Object[]>any()))
                .thenReturn(0L);  // not inTemplateOrBinding -> 403
        assertThrows(ServiceException.class, () -> service.readable(700L, 50L, 236L, null, null));
    }
}
