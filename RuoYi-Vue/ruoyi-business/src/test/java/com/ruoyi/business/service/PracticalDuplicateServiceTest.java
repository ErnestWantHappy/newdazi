package com.ruoyi.business.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.test.util.ReflectionTestUtils;
import com.ruoyi.business.domain.PracticalAttachment;
import com.ruoyi.business.domain.vo.PracticalSubmissionVo;
import com.ruoyi.business.mapper.BizStudentAnswerMapper;
import com.ruoyi.business.mapper.ClassroomSecurityMapper;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;

class PracticalDuplicateServiceTest
{
    private PracticalDuplicateService service;
    private BizStudentAnswerMapper answerMapper;
    private ClassroomSecurityMapper securityMapper;
    private GuideSheetAccessService access;

    @BeforeEach
    void setUp()
    {
        service = new PracticalDuplicateService();
        answerMapper = mock(BizStudentAnswerMapper.class);
        securityMapper = mock(ClassroomSecurityMapper.class);
        access = mock(GuideSheetAccessService.class);
        ReflectionTestUtils.setField(service, "studentAnswerMapper", answerMapper);
        ReflectionTestUtils.setField(service, "practicalArtifactService", mock(PracticalArtifactService.class));
        ReflectionTestUtils.setField(service, "securityMapper", securityMapper);
        ReflectionTestUtils.setField(service, "access", access);
    }

    @AfterEach
    void clearLogin()
    {
        SecurityContextHolder.clearContext();
    }

    @Test
    void sameFileAcrossTwoStudentsCreatesOneReviewGroup()
    {
        when(access.requireManageableLessonClassDept(10L, "2025", "1班")).thenReturn(9L);
        PracticalSubmissionVo first = submission(30L, "张三", repeated('a', 64), 101L);
        PracticalSubmissionVo second = submission(31L, "李四", repeated('a', 64), 102L);
        when(answerMapper.selectPracticalSubmissions(10L, 20L, "1", "2025", 9L))
                .thenReturn(Arrays.asList(first, second));
        when(securityMapper.selectAcknowledgedDuplicateShas(9L, "2025", "1", 10L, 20L))
                .thenReturn(Collections.emptyList());

        List<Map<String, Object>> groups = service.list(10L, 20L, "2025", "1班");

        assertEquals(1, groups.size());
        assertEquals(2, groups.get(0).get("studentCount"));
        assertFalse(Boolean.TRUE.equals(groups.get(0).get("acknowledged")));
    }

    @Test
    void oneStudentUploadingSameFileTwiceIsNotDuplicateBetweenStudents()
    {
        when(access.requireManageableLessonClassDept(10L, "2025", "1")).thenReturn(9L);
        PracticalSubmissionVo first = submission(30L, "张三", repeated('b', 64), 101L);
        PracticalAttachment extra = attachment(102L, "copy.docx", repeated('b', 64));
        List<PracticalAttachment> attachments = new ArrayList<>(first.getAttachments());
        attachments.add(extra);
        first.setAttachments(attachments);
        when(answerMapper.selectPracticalSubmissions(10L, 20L, "1", "2025", 9L))
                .thenReturn(Collections.singletonList(first));
        when(securityMapper.selectAcknowledgedDuplicateShas(9L, "2025", "1", 10L, 20L))
                .thenReturn(Collections.emptyList());

        assertTrue(service.list(10L, 20L, "2025", "1").isEmpty());
    }

    @Test
    void acknowledgeStoresNormalizedClassAndLowercaseSha()
    {
        loginAsStudent();
        when(access.requireManageableLessonClassDept(10L, "2025", "01")).thenReturn(9L);
        String sha = repeated('C', 64);
        PracticalSubmissionVo first = submission(30L, "张三", sha, 101L);
        PracticalSubmissionVo second = submission(31L, "李四", sha, 102L);
        when(answerMapper.selectPracticalSubmissions(10L, 20L, "1", "2025", 9L))
                .thenReturn(Arrays.asList(first, second));
        when(securityMapper.selectAcknowledgedDuplicateShas(9L, "2025", "1", 10L, 20L))
                .thenReturn(Collections.emptyList());

        service.acknowledge(10L, 20L, "2025", "01", sha);

        verify(securityMapper).upsertDuplicateAck(9L, "2025", "1", 10L, 20L,
                sha.toLowerCase(), 70L);
    }

    @Test
    void acknowledgeRejectsMissingDuplicateGroup()
    {
        loginAsStudent();
        when(access.requireManageableLessonClassDept(10L, "2025", "1")).thenReturn(9L);
        when(answerMapper.selectPracticalSubmissions(10L, 20L, "1", "2025", 9L))
                .thenReturn(Collections.emptyList());
        when(securityMapper.selectAcknowledgedDuplicateShas(9L, "2025", "1", 10L, 20L))
                .thenReturn(Collections.emptyList());

        assertThrows(ServiceException.class,
                () -> service.acknowledge(10L, 20L, "2025", "1", repeated('d', 64)));
        verify(securityMapper, never()).upsertDuplicateAck(any(), anyString(), anyString(),
                any(), any(), anyString(), any());
    }

    @Test
    void missingAckTableFallsBackToUnacknowledgedGroup()
    {
        when(access.requireManageableLessonClassDept(10L, "2025", "1")).thenReturn(9L);
        PracticalSubmissionVo first = submission(30L, "张三", repeated('e', 64), 101L);
        PracticalSubmissionVo second = submission(31L, "李四", repeated('e', 64), 102L);
        when(answerMapper.selectPracticalSubmissions(10L, 20L, "1", "2025", 9L))
                .thenReturn(Arrays.asList(first, second));
        when(securityMapper.selectAcknowledgedDuplicateShas(9L, "2025", "1", 10L, 20L))
                .thenThrow(new BadSqlGrammarException("selectAcknowledgedDuplicateShas", "select ...",
                        new SQLException("Table 'biz_practical_duplicate_ack' doesn't exist", "42S02", 1146)));

        List<Map<String, Object>> groups = service.list(10L, 20L, "2025", "1");

        assertEquals(1, groups.size());
        assertFalse(Boolean.TRUE.equals(groups.get(0).get("acknowledged")));
    }

    private static void loginAsStudent()
    {
        SysUser user = new SysUser();
        user.setUserId(70L);
        user.setDeptId(9L);
        LoginUser login = new LoginUser(70L, 9L, user, Collections.emptySet());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(login, null, Collections.emptyList()));
    }

    private static PracticalSubmissionVo submission(Long studentId, String name, String sha, Long answerId)
    {
        PracticalSubmissionVo row = new PracticalSubmissionVo();
        row.setStudentId(studentId);
        row.setStudentName(name);
        row.setStudentNo(String.valueOf(studentId));
        row.setAnswerId(answerId);
        row.setAttachments(new ArrayList<>(Collections.singletonList(
                attachment(answerId + 1000, "作业.docx", sha))));
        return row;
    }

    private static PracticalAttachment attachment(Long id, String name, String sha)
    {
        PracticalAttachment attachment = new PracticalAttachment();
        attachment.setAttachmentId(id);
        attachment.setOriginalFileName(name);
        attachment.setFileSize(120L);
        attachment.setSha256(sha);
        return attachment;
    }

    private static String repeated(char value, int count)
    {
        char[] chars = new char[count];
        Arrays.fill(chars, value);
        return new String(chars);
    }
}
