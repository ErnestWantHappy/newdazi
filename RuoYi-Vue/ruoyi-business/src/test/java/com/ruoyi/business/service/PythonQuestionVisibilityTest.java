package com.ruoyi.business.service;

import com.ruoyi.business.domain.BizQuestion;
import com.ruoyi.business.domain.dto.PythonQuestionImportRequest;
import com.ruoyi.business.mapper.ProgrammingJudgeMapper;
import com.ruoyi.business.security.PythonQuestionVisibility;
import com.ruoyi.common.exception.ServiceException;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class PythonQuestionVisibilityTest {
    @Test void defaultPublicAndPrivateAliases() {
        for (String value : new String[]{null, "  ", "是", "公开", "公共", "Y", "1", "true"})
            assertEquals("Y", PythonQuestionVisibility.normalize(value));
        for (String value : new String[]{"否", "隐藏", "私有", " 仅自己 ", "0", "n", "false"})
            assertEquals("N", PythonQuestionVisibility.normalize(value));
        assertThrows(ServiceException.class, () -> PythonQuestionVisibility.normalize("其他"));
    }

    @Test void onlyOwnerAndAdministratorCanAddPrivatePython() {
        BizQuestion q = new BizQuestion();
        q.setCreatorId(12L);
        q.setPracticalMode("PYTHON");
        for (String value : new String[]{"N", "0", null}) {
            q.setIsPublic(value);
            PythonQuestionVisibility.checkSelection(q, 12L);
            PythonQuestionVisibility.checkSelection(q, 1L);
            assertThrows(ServiceException.class, () -> PythonQuestionVisibility.checkSelection(q, 34L));
        }
        q.setIsPublic("Y");
        PythonQuestionVisibility.checkSelection(q, 34L);
        q.setPracticalMode("FILE");
        q.setIsPublic("N");
        PythonQuestionVisibility.checkSelection(q, 34L);
    }

    @Test void invalidVisibilityReportsRowBeforeIssuingConfirmation() {
        PythonQuestionImportService service = new PythonQuestionImportService();
        ReflectionTestUtils.setField(service, "programmingMapper", mock(ProgrammingJudgeMapper.class));
        PythonQuestionImportRequest request = new PythonQuestionImportRequest();
        for (String value : new String[]{"隐藏", "", "拼写错误"}) {
            PythonQuestionImportRequest.QuestionRow row = new PythonQuestionImportRequest.QuestionRow();
            row.setIsPublic(value);
            row.setTitle("标题" + value);
            row.setExternalId("Q" + value);
            request.getQuestions().add(row);
        }
        Map<String, Object> report = service.preview(request, 12L);
        assertEquals("N", request.getQuestions().get(0).getIsPublic());
        assertEquals("Y", request.getQuestions().get(1).getIsPublic());
        assertTrue(report.get("errors").toString().contains("第 4 行：是否公开"));
        assertEquals(false, report.get("ready"));
        assertNull(report.get("confirmToken"));
    }
}
