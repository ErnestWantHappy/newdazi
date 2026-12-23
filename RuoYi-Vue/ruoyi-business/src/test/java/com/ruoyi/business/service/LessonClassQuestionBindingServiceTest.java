package com.ruoyi.business.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.ruoyi.business.domain.BizLessonClassQuestion;
import com.ruoyi.business.domain.BizLessonQuestion;
import com.ruoyi.business.mapper.BizLessonClassQuestionMapper;
import com.ruoyi.business.mapper.BizLessonQuestionMapper;
import com.ruoyi.common.exception.ServiceException;

@ExtendWith(MockitoExtension.class)
class LessonClassQuestionBindingServiceTest
{
    @Mock
    private BizLessonClassQuestionMapper bindingMapper;

    @Mock
    private BizLessonQuestionMapper lessonQuestionMapper;

    private LessonClassQuestionBindingService service;

    @BeforeEach
    void setUp()
    {
        service = new LessonClassQuestionBindingService();
        ReflectionTestUtils.setField(service, "bindingMapper", bindingMapper);
        ReflectionTestUtils.setField(service, "lessonQuestionMapper", lessonQuestionMapper);
    }

    @Test
    void activeAnsweredClassCannotChangeQuestionSet()
    {
        when(bindingMapper.selectClassScopes(9L, 10L, "2026"))
                .thenReturn(Collections.singletonList(scope("2", 1)));
        BizLessonClassQuestion existing = binding("2", 50L, true);
        when(bindingMapper.selectByClass(9L, 10L, "2026", "2"))
                .thenReturn(Collections.singletonList(existing));
        when(bindingMapper.countClassEvidence(9L, 10L, "2026", "2")).thenReturn(3);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.prepareQuestionChange(9L, 10L, "2026",
                        Collections.singletonList(relation(50L)),
                        Collections.singletonList(relation(51L)),
                        Collections.singletonList("2"), "teacher"));

        assertEquals(true, error.getMessage().contains("已有作答"));
        verify(bindingMapper, never()).deleteByClass(9L, 10L, "2026", "2");
    }

    @Test
    void historicalClassKeepsOldQuestionWhileUnstartedCurrentClassGetsNewSet()
    {
        when(bindingMapper.selectClassScopes(9L, 10L, "2026"))
                .thenReturn(Arrays.asList(scope("1", 0), scope("2", 1)));
        BizLessonClassQuestion old = binding("1", 50L, true);
        when(bindingMapper.selectByClass(9L, 10L, "2026", "1"))
                .thenReturn(Collections.singletonList(old));
        when(bindingMapper.countClassEvidence(9L, 10L, "2026", "1")).thenReturn(40);
        when(bindingMapper.selectByClass(9L, 10L, "2026", "2"))
                .thenReturn(Collections.emptyList());
        when(bindingMapper.countClassEvidence(9L, 10L, "2026", "2")).thenReturn(0);

        service.prepareQuestionChange(9L, 10L, "2026",
                Collections.singletonList(relation(50L)),
                Collections.singletonList(relation(51L)),
                Collections.singletonList("2"), "teacher");

        verify(bindingMapper).lockByClass(9L, 10L, "2026", "1");
        verify(bindingMapper, never()).deleteByClass(9L, 10L, "2026", "1");
        verify(bindingMapper).deleteByClass(9L, 10L, "2026", "2");
        ArgumentCaptor<List<BizLessonClassQuestion>> rows =
                ArgumentCaptor.forClass(List.class);
        verify(bindingMapper).batchInsertIgnore(rows.capture());
        assertEquals(1, rows.getValue().size());
        assertEquals(Long.valueOf(51L), rows.getValue().get(0).getQuestionId());
        assertEquals("2", rows.getValue().get(0).getClassCode());
    }

    @Test
    void ensureBindingCopiesCurrentQuestionsAndLocksWhenEvidenceExists()
    {
        when(bindingMapper.selectByClass(9L, 10L, "2026", "1"))
                .thenReturn(Collections.emptyList())
                .thenReturn(Collections.emptyList())
                .thenReturn(Collections.singletonList(binding("1", 50L, true)));
        when(lessonQuestionMapper.selectByLessonId(9L))
                .thenReturn(Collections.singletonList(relation(50L)));
        when(bindingMapper.countClassEvidence(9L, 10L, "2026", "1")).thenReturn(2);

        List<BizLessonClassQuestion> rows = service.ensureBinding(9L, 10L, "2026", "1班");

        assertEquals(1, rows.size());
        verify(bindingMapper).lockLesson(9L);
        verify(bindingMapper).lockCurrentAssignment(9L, 10L, "2026", "1");
        verify(bindingMapper).batchInsertIgnore(anyList());
        verify(bindingMapper).lockByClass(9L, 10L, "2026", "1");
    }

    @Test
    void existingEditableBindingLocksImmediatelyWhenEvidenceAppears()
    {
        when(bindingMapper.selectByClass(9L, 10L, "2026", "1"))
                .thenReturn(Collections.singletonList(binding("1", 50L, false)))
                .thenReturn(Collections.singletonList(binding("1", 50L, false)))
                .thenReturn(Collections.singletonList(binding("1", 50L, true)));
        when(bindingMapper.countClassEvidence(9L, 10L, "2026", "1")).thenReturn(1);

        List<BizLessonClassQuestion> rows = service.ensureBinding(
                9L, 10L, "2026", "01班");

        assertEquals(true, rows.get(0).getLockedAt() != null);
        verify(bindingMapper).lockByClass(9L, 10L, "2026", "1");
    }

    @Test
    void lockedBindingTakesLockFreeFastPath()
    {
        when(bindingMapper.selectByClass(9L, 10L, "2026", "1"))
                .thenReturn(Collections.singletonList(binding("1", 50L, true)));

        List<BizLessonClassQuestion> rows = service.ensureBinding(9L, 10L, "2026", "01班");

        assertEquals(1, rows.size());
        verify(bindingMapper, never()).lockLesson(9L);
        verify(bindingMapper, never()).lockCurrentAssignment(9L, 10L, "2026", "1");
        verify(bindingMapper, never()).countClassEvidence(9L, 10L, "2026", "1");
    }

    @Test
    void readOnlyTransactionNeverLocksOrInsertsAndFallsBackToTemplateWhenEmpty()
    {
        TransactionSynchronizationManager.setCurrentTransactionReadOnly(true);
        try
        {
            when(bindingMapper.selectByClass(9L, 10L, "2026", "1"))
                    .thenReturn(Collections.emptyList());

            service.selectQuestionsForClass(9L, 10L, "2026", "1");

            verify(bindingMapper, never()).lockLesson(9L);
            verify(bindingMapper, never()).lockCurrentAssignment(9L, 10L, "2026", "1");
            verify(bindingMapper, never()).batchInsertIgnore(anyList());
            verify(lessonQuestionMapper).selectDetailsByLessonId(9L);
        }
        finally
        {
            TransactionSynchronizationManager.setCurrentTransactionReadOnly(false);
        }
    }

    @Test
    void lockedHistoricalClassWithModifiedSetIsNotOverwrittenOnReassignMetaChange()
    {
        when(bindingMapper.selectClassScopes(9L, 10L, "2026"))
                .thenReturn(Collections.singletonList(scope("1", 1)));
        when(bindingMapper.selectByClass(9L, 10L, "2026", "1"))
                .thenReturn(Collections.singletonList(binding("1", 40L, true)));
        when(bindingMapper.countClassEvidence(9L, 10L, "2026", "1")).thenReturn(0);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.prepareQuestionChange(9L, 10L, "2026",
                        Collections.singletonList(relation(50L)),
                        Collections.singletonList(relation(51L)),
                        Collections.singletonList("1"), "teacher"));
        assertEquals(true, error.getMessage().contains("已有作答"));

        service.prepareQuestionChange(9L, 10L, "2026",
                Collections.singletonList(relation(50L)),
                Collections.singletonList(relation(50L)),
                Collections.singletonList("1"), "teacher");
        verify(bindingMapper, never()).updateQuestionMeta(
                eq(9L), eq(10L), eq("2026"), eq("1"), eq(50L), eq(50L), eq(1L), eq(null));
    }

    private Map<String, Object> scope(String classCode, int currentAssigned)
    {
        Map<String, Object> scope = new LinkedHashMap<>();
        scope.put("classCode", classCode);
        scope.put("currentAssigned", currentAssigned);
        return scope;
    }

    private BizLessonQuestion relation(Long questionId)
    {
        BizLessonQuestion relation = new BizLessonQuestion();
        relation.setQuestionId(questionId);
        relation.setQuestionScore(50L);
        relation.setOrderNum(1L);
        return relation;
    }

    private BizLessonClassQuestion binding(String classCode, Long questionId, boolean locked)
    {
        BizLessonClassQuestion row = new BizLessonClassQuestion();
        row.setClassCode(classCode);
        row.setQuestionId(questionId);
        row.setQuestionScore(50L);
        row.setOrderNum(1L);
        row.setLockedAt(locked ? new Date() : null);
        return row;
    }
}
