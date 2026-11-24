package com.ruoyi.business.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import com.ruoyi.business.mapper.BizExtensionClassMapper;
import com.ruoyi.business.mapper.PythonPracticeMapper;
import com.ruoyi.common.core.domain.entity.SysDept;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.system.mapper.SysDeptMapper;

/** 题单目标班级的角色口径：只要具备 teacher 角色（含兼任教研员）就能选择本校拓展班。 */
class PythonPracticeManagedClassesTest {
    private PythonPracticeService service;
    private PythonPracticeMapper mapper;
    private BizExtensionClassMapper extensionMapper;
    private ExtensionClassService extensionService;
    private SysDeptMapper depts;

    @BeforeEach void setUp() {
        service = new PythonPracticeService();
        mapper = mock(PythonPracticeMapper.class);
        extensionMapper = mock(BizExtensionClassMapper.class);
        extensionService = mock(ExtensionClassService.class);
        depts = mock(SysDeptMapper.class);
        ReflectionTestUtils.setField(service, "mapper", mapper);
        ReflectionTestUtils.setField(service, "extensionMapper", extensionMapper);
        ReflectionTestUtils.setField(service, "extensionService", extensionService);
        ReflectionTestUtils.setField(service, "deptMapper", depts);
        SysDept school = new SysDept(); school.setSchoolType("1");
        when(depts.selectDeptById(10L)).thenReturn(school);
    }

    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    @Test void dualRoleTeacherSeesActiveExtensionClasses() {
        loginRoles(20L, 10L, "teacher", "researcher");
        when(mapper.selectManagedClasses(eq(20L), eq(10L), eq(true))).thenReturn(new ArrayList<>());
        when(extensionService.admin()).thenReturn(false);
        when(extensionMapper.classes(eq(10L), eq(20L))).thenReturn(new ArrayList<>(Arrays.asList(
                row("extension_class_id", 4L, "class_name", "python2026", "status", "ACTIVE", "member_count", 30),
                row("extension_class_id", 5L, "class_name", "已归档", "status", "ARCHIVED", "member_count", 3))));

        List<Map<String,Object>> classes = service.managedClasses(20L, 10L);

        assertEquals(1, classes.size());
        assertEquals(4L, classes.get(0).get("extension_class_id"));
        assertEquals("拓展班 · python2026", classes.get(0).get("class_label"));
        assertEquals(30, classes.get(0).get("student_count"));
        verify(extensionMapper).classes(10L, 20L);
    }

    @Test void pureResearcherDoesNotSeeExtensionClasses() {
        loginRoles(22L, 10L, "researcher");
        when(mapper.selectManagedClasses(eq(22L), eq(10L), eq(true))).thenReturn(new ArrayList<>());

        List<Map<String,Object>> classes = service.managedClasses(22L, 10L);

        assertTrue(classes.isEmpty());
        verify(extensionMapper, never()).classes(anyLong(), any());
    }

    private void loginRoles(Long userId, Long deptId, String... roles) {
        SysUser user = new SysUser(); user.setUserId(userId); user.setDeptId(deptId); user.setUserName("test");
        List<SysRole> list = new ArrayList<>();
        for (String role : roles) { SysRole r = new SysRole(); r.setRoleKey(role); list.add(r); }
        user.setRoles(list);
        LoginUser login = new LoginUser(userId, deptId, user, Collections.emptySet());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(login, null, Collections.emptyList()));
    }

    private static Map<String,Object> row(Object... values) {
        Map<String,Object> row = new HashMap<>();
        for (int i = 0; i < values.length; i += 2) row.put((String) values[i], values[i + 1]);
        return row;
    }
}
