package com.ruoyi.business.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import com.ruoyi.business.service.FlowchartService;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.core.domain.AjaxResult;

class FlowchartControllerTest {
    @AfterEach
    void clearLogin() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void questionPreviewShouldReturnAnswerJsonWithoutEditingConfig() {
        login(20L);
        FlowchartService service = mock(FlowchartService.class);
        Map<String, Object> preview = new HashMap<>();
        preview.put("questionId", 1L);
        preview.put("starterJson", "{\"nodes\":[]}");
        preview.put("answerJson", "{\"nodes\":[{\"id\":\"answer\"}]}");
        preview.put("configReady", true);
        when(service.teacherPreview(eq(1L), eq(20L), anyBoolean())).thenReturn(preview);
        FlowchartController controller = new FlowchartController(service);

        AjaxResult result = controller.questionPreview(1L);

        assertEquals(preview, result.get("data"));
        Map<?, ?> data = (Map<?, ?>) result.get("data");
        assertEquals("{\"nodes\":[{\"id\":\"answer\"}]}", data.get("answerJson"));
        assertFalse(data.containsKey("rulesJson"));
        assertFalse(data.containsKey("permissionsJson"));
    }

    private void login(Long userId) {
        SysUser user = new SysUser();
        user.setUserId(userId);
        user.setUserName("preview-user");
        user.setRoles(Collections.emptyList());
        LoginUser loginUser = new LoginUser(userId, 1L, user, Collections.emptySet());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(loginUser, null, Collections.emptyList()));
    }
    @Test
    void generateRulesShouldReturnJsonInDataInsteadOfMessage() {
        FlowchartService service = mock(FlowchartService.class);
        when(service.generateRules("answer-json")).thenReturn("[{\"id\":\"node:n1\"}]");
        FlowchartController controller = new FlowchartController(service);

        AjaxResult result = controller.generateRules(
                Collections.<String, Object>singletonMap("answerJson", "answer-json"));

        assertEquals("操作成功", result.get("msg"));
        assertEquals("[{\"id\":\"node:n1\"}]", result.get("data"));
    }
}
