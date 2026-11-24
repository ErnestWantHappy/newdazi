package com.ruoyi.business.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import com.ruoyi.business.domain.BizQuestion;
import com.ruoyi.business.domain.BizScoringItem;
import com.ruoyi.business.mapper.BizQuestionMapper;
import com.ruoyi.business.mapper.BizScoringItemMapper;
import com.ruoyi.business.mapper.FlowchartMapper;
import com.ruoyi.business.mapper.PracticalArtifactMapper;
import com.ruoyi.business.mapper.ProgrammingJudgeMapper;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;

/**
 * 2026-11-24 线上实测（教师 683484 保存文件操作题 500）：评分项名称为空时
 * 动态 SQL 跳过 item_name 列，数据库因该列非空无默认值而拒绝，教师只看到保存失败。
 * 保存链路必须前置校验并给出可读提示，而不是落到 SQL 异常。
 */
@ExtendWith(MockitoExtension.class)
class BizQuestionScoringItemNameTest
{
    @Mock private BizQuestionMapper bizQuestionMapper;
    @Mock private BizScoringItemMapper bizScoringItemMapper;
    @Mock private ProgrammingJudgeMapper programmingJudgeMapper;
    @Mock private PracticalArtifactMapper practicalArtifactMapper;
    @Mock private FlowchartMapper flowchartMapper;

    private BizQuestionServiceImpl service;

    @BeforeEach
    void setUp()
    {
        service = new BizQuestionServiceImpl();
        ReflectionTestUtils.setField(service, "bizQuestionMapper", bizQuestionMapper);
        ReflectionTestUtils.setField(service, "bizScoringItemMapper", bizScoringItemMapper);
        ReflectionTestUtils.setField(service, "programmingJudgeMapper", programmingJudgeMapper);
        ReflectionTestUtils.setField(service, "practicalArtifactMapper", practicalArtifactMapper);
        ReflectionTestUtils.setField(service, "flowchartMapper", flowchartMapper);

        LoginUser loginUser = new LoginUser(1L, 100L, new SysUser(), java.util.Collections.emptySet());
        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(loginUser, null, java.util.Collections.emptyList());
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    @AfterEach
    void tearDown()
    {
        SecurityContextHolder.clearContext();
    }

    private BizQuestion filePracticalQuestion()
    {
        BizQuestion question = new BizQuestion();
        question.setQuestionId(2033L);
        question.setQuestionType("practical");
        question.setPracticalMode("FILE");
        question.setQuestionContent("文件操作题题干");
        return question;
    }

    private BizScoringItem item(String name)
    {
        BizScoringItem item = new BizScoringItem();
        item.setItemName(name);
        item.setItemScore(10);
        return item;
    }

    @Test
    void shouldRejectBlankItemNameWithReadableMessage()
    {
        BizQuestion question = filePracticalQuestion();
        question.setScoringItems(Arrays.asList(item("完成封面"), item("  ")));
        when(bizQuestionMapper.updateBizQuestion(question)).thenReturn(1);

        ServiceException error = assertThrows(ServiceException.class, () -> service.updateBizQuestion(question));
        assertTrue(error.getMessage().contains("第 2 项"));
        // 逐项插入：第 1 项（合法）已入队，到第 2 项才中断；整体事务回滚由 @Transactional 保证。
        verify(bizScoringItemMapper, org.mockito.Mockito.times(1)).insertBizScoringItem(any(BizScoringItem.class));
    }

    @Test
    void shouldRejectNullItemName()
    {
        BizQuestion question = filePracticalQuestion();
        question.setScoringItems(Collections.singletonList(item(null)));
        when(bizQuestionMapper.updateBizQuestion(question)).thenReturn(1);

        ServiceException error = assertThrows(ServiceException.class, () -> service.updateBizQuestion(question));
        assertTrue(error.getMessage().contains("评分项名称不能为空"));
        verify(bizScoringItemMapper, never()).insertBizScoringItem(any(BizScoringItem.class));
    }

    @Test
    void shouldInsertItemsWhenAllNamesPresent()
    {
        BizQuestion question = filePracticalQuestion();
        question.setScoringItems(Arrays.asList(item("完成封面"), item("格式规范")));
        when(bizQuestionMapper.updateBizQuestion(question)).thenReturn(1);

        assertEquals(1, service.updateBizQuestion(question));
        verify(bizScoringItemMapper, org.mockito.Mockito.times(2)).insertBizScoringItem(any(BizScoringItem.class));
    }
}
