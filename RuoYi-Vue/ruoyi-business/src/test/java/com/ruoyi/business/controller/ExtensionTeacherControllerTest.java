package com.ruoyi.business.controller;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.business.service.ExtensionClassService;

/** 固定前端代理使用的三个路由与参数名，避免联调时路径/字段漂移。 */
class ExtensionTeacherControllerTest {
    private ExtensionClassService service;
    private MockMvc mvc;

    @BeforeEach void setUp() {
        service = mock(ExtensionClassService.class);
        ExtensionTeacherController controller = new ExtensionTeacherController();
        ReflectionTestUtils.setField(controller, "service", service);
        mvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test void importUsesMultipartFileFieldAndReturnsRowReport() throws Exception {
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("message", "导入完成：成功加入2名学生");
        result.put("successCount", 2); result.put("skippedCount", 0); result.put("errorCount", 0);
        when(service.importMembers(eq(3L), any(MultipartFile.class))).thenReturn(result);
        MockMultipartFile file = new MockMultipartFile("file", "members.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", new byte[]{1,2,3});

        mvc.perform(multipart("/business/extension/teacher/classes/3/members/import").file(file))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.msg").value("导入完成：成功加入2名学生"))
                .andExpect(jsonPath("$.data.successCount").value(2));
        verify(service).importMembers(eq(3L), any(MultipartFile.class));
    }

    @Test void candidatesAcceptKeywordGradeAndClassFilters() throws Exception {
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("items", Collections.emptyList()); result.put("truncated", false);
        when(service.candidates("张", "2025", "1")).thenReturn(result);

        mvc.perform(get("/business/extension/teacher/candidates")
                        .param("keyword", "张").param("entryYear", "2025").param("classCode", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.truncated").value(false));
        verify(service).candidates("张", "2025", "1");
    }

    @Test void candidateFiltersExposeStageAndClassOptions() throws Exception {
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("schoolType", "1"); result.put("entryYears", Collections.emptyList());
        when(service.candidateFilters()).thenReturn(result);

        mvc.perform(get("/business/extension/teacher/candidate-filters"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.schoolType").value("1"));
        verify(service).candidateFilters();
    }

    @Test void renameMemberAcceptsDisplayNameBody() throws Exception {
        mvc.perform(put("/business/extension/teacher/classes/3/members/9/name")
                        .contentType("application/json")
                        .content("{\"displayName\":\"小四\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(service).renameMember(3L, 9L, "小四");
    }

    @Test void addLessonMembersReturnsAddedCount() throws Exception {
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("added", 2);
        when(service.addLessonMembers(eq(3L), eq(8L), anyList())).thenReturn(result);

        mvc.perform(post("/business/extension/teacher/classes/3/lessons/8/members")
                        .contentType("application/json")
                        .content("{\"studentIds\":[9,10]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.added").value(2));
        verify(service).addLessonMembers(eq(3L), eq(8L), argThat(ids -> ids.size() == 2
                && ids.contains(9L) && ids.contains(10L)));
    }

    @Test void resetMemberPasswordUsesExtensionMemberRoute() throws Exception {
        mvc.perform(put("/business/extension/teacher/classes/3/members/9/reset-password"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        verify(service).resetMemberPassword(3L, 9L);
    }
}
