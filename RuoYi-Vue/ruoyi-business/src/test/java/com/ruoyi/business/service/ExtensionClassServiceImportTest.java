package com.ruoyi.business.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.*;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import com.ruoyi.business.mapper.BizExtensionClassMapper;
import com.ruoyi.business.mapper.BizStudentMapper;
import com.ruoyi.business.util.AcademicYearUtils;
import com.ruoyi.common.core.domain.entity.SysDept;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.system.mapper.SysDeptMapper;

/** Excel 导入的业务口径：本校精确匹配、复用 add 副作用、逐行给出成功/跳过/错误。 */
class ExtensionClassServiceImportTest {
    private ExtensionClassService service;
    private BizExtensionClassMapper mapper;
    private BizStudentMapper students;
    private SysDeptMapper depts;
    private Map<String,Object> group;

    @BeforeEach void setup() {
        service = new ExtensionClassService();
        mapper = mock(BizExtensionClassMapper.class);
        students = mock(BizStudentMapper.class);
        depts = mock(SysDeptMapper.class);
        ReflectionTestUtils.setField(service, "mapper", mapper);
        ReflectionTestUtils.setField(service, "studentMapper", students);
        ReflectionTestUtils.setField(service, "deptMapper", depts);
        ReflectionTestUtils.setField(service, "memberWorkbookReader", new ExtensionMemberWorkbookReader());
        group = row("extension_class_id", 3L, "dept_id", 10L, "owner_user_id", 20L, "status", "ACTIVE", "legacy_flag", 0);
        when(mapper.find(3L)).thenReturn(group);
        SysDept school = new SysDept(); school.setSchoolType("1");
        when(depts.selectDeptById(10L)).thenReturn(school);
        login(20L, 10L, "teacher");
        when(mapper.lockStudent(anyLong())).thenAnswer(inv ->
                student((Long) inv.getArgument(0), "锁定学生", currentEntryYear(), "1"));
        when(mapper.memberships(anyCollection())).thenReturn(Collections.emptyList());
        when(mapper.membership(anyLong())).thenReturn(null);
        when(mapper.carrier(anyLong(), anyString(), anyString())).thenReturn(null);
        when(mapper.matchStudents(anyLong(), anyCollection(), anyCollection()))
                .thenReturn(Collections.emptyList());
    }

    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    @Test void importsExactlyMatchedStudentsAndReusesAddSideEffects() throws Exception {
        when(mapper.matchStudents(eq(10L), anyCollection(), anyCollection()))
                .thenReturn(Arrays.asList(student(101L, "张三", currentEntryYear(), "1"),
                        student(102L, "李四", currentEntryYear(), "1")));
        Map<String,Object> result = service.importMembers(3L, file(workbook(
                new String[]{"姓名","入学年份","班级"},
                new String[]{"张三", currentEntryYear(), "1"},
                new String[]{"李四", currentEntryYear(), "1"})));

        assertEquals(2, result.get("successCount"));
        assertEquals(0, result.get("skippedCount"));
        assertEquals(0, result.get("errorCount"));
        assertEquals(2, ((List<?>) result.get("success")).size());
        verify(mapper, times(2)).addMember(anyMap());
        verify(mapper).joinPublishedPlans(3L, 101L);
        verify(mapper).joinPublishedPlans(3L, 102L);
        verify(mapper).resetSpace(101L);
        verify(mapper).resetSpace(102L);
    }

    @Test void numberedNicknameInSchoolMatchesPlainWorkbookName() throws Exception {
        when(mapper.matchStudents(eq(10L), anyCollection(), anyCollection()))
                .thenReturn(Collections.singletonList(student(101L, "21刘洋", currentEntryYear(), "1")));
        Map<String,Object> result = service.importMembers(3L, file(workbook(
                new String[]{"姓名","入学年份","班级"}, new String[]{"刘洋", currentEntryYear(), "1"})));

        assertEquals(1, result.get("successCount"));
        assertEquals(0, result.get("errorCount"));
        verify(mapper).addMember(anyMap());
    }

    @Test void spacedNumberNicknameInSchoolMatchesPlainWorkbookName() throws Exception {
        when(mapper.matchStudents(eq(10L), anyCollection(), anyCollection()))
                .thenReturn(Collections.singletonList(student(101L, "12 赖林乐", currentEntryYear(), "1")));
        Map<String,Object> result = service.importMembers(3L, file(workbook(
                new String[]{"姓名","入学年份","班级"}, new String[]{"赖林乐", currentEntryYear(), "1"})));

        assertEquals(1, result.get("successCount"));
        assertEquals(0, result.get("errorCount"));
        verify(mapper).addMember(anyMap());
    }

    @Test void sameNameAmbiguityIsStillRejectedWithNumberedNicknames() throws Exception {
        when(mapper.matchStudents(eq(10L), anyCollection(), anyCollection()))
                .thenReturn(Arrays.asList(student(101L, "21张三", currentEntryYear(), "1"),
                        student(102L, "22张三", currentEntryYear(), "1")));
        Map<String,Object> result = service.importMembers(3L, file(workbook(
                new String[]{"姓名","入学年份","班级"}, new String[]{"张三", currentEntryYear(), "1"})));

        assertEquals(0, result.get("successCount"));
        assertEquals(1, result.get("errorCount"));
        assertTrue(String.valueOf(((Map<?,?>) ((List<?>) result.get("errors")).get(0)).get("message")).contains("无法唯一确定"));
        verify(mapper, never()).addMember(anyMap());
    }

    @Test void reportsMixedSuccessSkipAndErrorWithoutFalseSuccess() throws Exception {
        when(mapper.matchStudents(eq(10L), anyCollection(), anyCollection()))
                .thenReturn(Arrays.asList(student(101L, "张三", currentEntryYear(), "1"),
                        student(102L, "李四", currentEntryYear(), "1")));
        when(mapper.memberships(anyCollection())).thenReturn(Collections.singletonList(
                row("student_id", 102L, "extension_class_id", 3L, "class_name", "本班", "status", "ACTIVE")));
        Map<String,Object> result = service.importMembers(3L, file(workbook(
                new String[]{"姓名","入学年份","班级"},
                new String[]{"张三", currentEntryYear(), "1"},
                new String[]{"李四", currentEntryYear(), "1"},
                new String[]{"张三", currentEntryYear(), "1"},
                new String[]{"王五", currentEntryYear(), "1"})));

        assertEquals(4, result.get("total"));
        assertEquals(1, result.get("successCount"));
        assertEquals(2, result.get("skippedCount"));
        assertEquals(1, result.get("errorCount"));
        assertEquals(1, ((List<?>) result.get("success")).size());
        assertEquals(2, ((List<?>) result.get("skipped")).size());
        assertEquals(1, ((List<?>) result.get("errors")).size());
        assertTrue(String.valueOf(result.get("message")).contains("成功1人"));
        verify(mapper, times(1)).addMember(anyMap());
    }

    @Test void alreadyInOtherClassIsAnErrorAndNothingIsInserted() throws Exception {
        when(mapper.matchStudents(eq(10L), anyCollection(), anyCollection()))
                .thenReturn(Collections.singletonList(student(101L, "张三", currentEntryYear(), "1")));
        when(mapper.memberships(anyCollection())).thenReturn(Collections.singletonList(
                row("student_id", 101L, "extension_class_id", 4L, "class_name", "周五拓展班", "status", "ACTIVE")));
        Map<String,Object> result = service.importMembers(3L, file(workbook(
                new String[]{"姓名","入学年份","班级"}, new String[]{"张三", currentEntryYear(), "1"})));

        assertEquals(0, result.get("successCount"));
        assertEquals(1, result.get("errorCount"));
        assertTrue(String.valueOf(((Map<?,?>) ((List<?>) result.get("errors")).get(0)).get("message")).contains("其他拓展班"));
        verify(mapper, never()).addMember(anyMap());
    }

    @Test void ambiguousMatchIsRejectedInsteadOfGuessing() throws Exception {
        when(mapper.matchStudents(eq(10L), anyCollection(), anyCollection()))
                .thenReturn(Arrays.asList(student(101L, "张三", currentEntryYear(), "1"),
                        student(102L, "张三", currentEntryYear(), "1")));
        Map<String,Object> result = service.importMembers(3L, file(workbook(
                new String[]{"姓名","入学年份","班级"}, new String[]{"张三", currentEntryYear(), "1"})));

        assertEquals(0, result.get("successCount"));
        assertEquals(1, result.get("errorCount"));
        assertTrue(String.valueOf(((Map<?,?>) ((List<?>) result.get("errors")).get(0)).get("message")).contains("无法唯一确定"));
        verify(mapper, never()).addMember(anyMap());
    }

    @Test void noMatchIsReportedAsNotInThisSchool() throws Exception {
        Map<String,Object> result = service.importMembers(3L, file(workbook(
                new String[]{"姓名","入学年份","班级"}, new String[]{"外校学生", currentEntryYear(), "1"})));

        assertEquals(0, result.get("successCount"));
        assertEquals(1, result.get("errorCount"));
        assertTrue(String.valueOf(((Map<?,?>) ((List<?>) result.get("errors")).get(0)).get("message")).contains("本校"));
        verify(mapper, never()).addMember(anyMap());
    }

    @Test void crossSchoolMatchIsRejectedEvenIfMapperLeaksIt() throws Exception {
        Map<String,Object> otherSchool = student(101L, "张三", currentEntryYear(), "1");
        otherSchool.put("dept_id", 11L);
        when(mapper.matchStudents(eq(10L), anyCollection(), anyCollection()))
                .thenReturn(Collections.singletonList(otherSchool));
        Map<String,Object> result = service.importMembers(3L, file(workbook(
                new String[]{"姓名","入学年份","班级"}, new String[]{"张三", currentEntryYear(), "1"})));

        assertEquals(0, result.get("successCount"));
        assertEquals(1, result.get("errorCount"));
        assertTrue(String.valueOf(((Map<?,?>) ((List<?>) result.get("errors")).get(0)).get("message")).contains("本校"));
        verify(mapper, never()).addMember(anyMap());
    }

    @Test void inactiveStudentIsRejected() throws Exception {
        when(mapper.matchStudents(eq(10L), anyCollection(), anyCollection()))
                .thenReturn(Collections.singletonList(row("student_id", 101L, "student_no", "01",
                        "student_name", "张三", "entry_year", currentEntryYear(), "class_code", "1",
                        "status", "1", "del_flag", "0", "dept_id", 10L)));
        Map<String,Object> result = service.importMembers(3L, file(workbook(
                new String[]{"姓名","入学年份","班级"}, new String[]{"张三", currentEntryYear(), "1"})));

        assertEquals(1, result.get("errorCount"));
        assertTrue(String.valueOf(((Map<?,?>) ((List<?>) result.get("errors")).get(0)).get("message")).contains("停用"));
        verify(mapper, never()).addMember(anyMap());
    }

    @Test void graduatedEntryYearIsRejectedBeforeAdd() throws Exception {
        String graduated = String.valueOf(AcademicYearUtils.resolveAcademicStartYear(LocalDate.now()) - 6);
        when(mapper.matchStudents(eq(10L), anyCollection(), anyCollection()))
                .thenReturn(Collections.singletonList(student(101L, "张三", graduated, "1")));
        Map<String,Object> result = service.importMembers(3L, file(workbook(
                new String[]{"姓名","入学年份","班级"}, new String[]{"张三", graduated, "1"})));

        assertEquals(1, result.get("errorCount"));
        assertTrue(String.valueOf(((Map<?,?>) ((List<?>) result.get("errors")).get(0)).get("message")).contains("已毕业"));
        verify(mapper, never()).addMember(anyMap());
    }

    @Test void legacyCarrierAccountIsRejected() throws Exception {
        when(mapper.matchStudents(eq(10L), anyCollection(), anyCollection()))
                .thenReturn(Collections.singletonList(student(101L, "张三", currentEntryYear(), "1")));
        when(mapper.carrier(10L, currentEntryYear(), "1")).thenReturn(row("extension_class_id", 9L));
        Map<String,Object> result = service.importMembers(3L, file(workbook(
                new String[]{"姓名","入学年份","班级"}, new String[]{"张三", currentEntryYear(), "1"})));

        assertEquals(1, result.get("errorCount"));
        assertTrue(String.valueOf(((Map<?,?>) ((List<?>) result.get("errors")).get(0)).get("message")).contains("历史拓展账号"));
        verify(mapper, never()).addMember(anyMap());
    }

    @Test void invalidEntryYearIsReportedWithoutQueryingMatches() throws Exception {
        Map<String,Object> result = service.importMembers(3L, file(workbook(
                new String[]{"姓名","入学年份","班级"}, new String[]{"张三", "25", "1"})));

        assertEquals(1, result.get("errorCount"));
        verify(mapper, never()).matchStudents(anyLong(), anyCollection(), anyCollection());
        verify(mapper, never()).addMember(anyMap());
    }

    @Test void moreThanTwoHundredSuccessesAreAddedInBatchesButOneTransaction() throws Exception {
        List<String[]> rows = new ArrayList<>();
        List<Map<String,Object>> matches = new ArrayList<>();
        for (int i = 0; i < 201; i++) {
            String name = "学生" + i;
            rows.add(new String[]{name, currentEntryYear(), "1"});
            matches.add(student(1000L + i, name, currentEntryYear(), "1"));
        }
        when(mapper.matchStudents(eq(10L), anyCollection(), anyCollection())).thenReturn(matches);
        Map<String,Object> result = service.importMembers(3L, file(workbook(
                new String[]{"姓名","入学年份","班级"}, rows.toArray(new String[0][]))));

        assertEquals(201, result.get("successCount"));
        verify(mapper, times(201)).addMember(anyMap());
        verify(mapper).joinPublishedPlans(3L, 1000L);
        verify(mapper).joinPublishedPlans(3L, 1200L);
    }

    @Test void archivedClassRejectsImportBeforeReadingMembers() throws Exception {
        group.put("status", "ARCHIVED");
        assertThrows(ServiceException.class, () -> service.importMembers(3L, file(workbook(
                new String[]{"姓名","入学年份","班级"}, new String[]{"张三", currentEntryYear(), "1"}))));
        verify(mapper, never()).matchStudents(anyLong(), anyCollection(), anyCollection());
        verify(mapper, never()).addMember(anyMap());
    }

    private void login(Long userId, Long deptId, String role) {
        SysUser user = new SysUser(); user.setUserId(userId); user.setDeptId(deptId); user.setUserName("test");
        SysRole r = new SysRole(); r.setRoleKey(role); user.setRoles(Collections.singletonList(r));
        LoginUser login = new LoginUser(userId, deptId, user, Collections.emptySet());
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(login, null, Collections.emptyList()));
    }

    private static Map<String,Object> row(Object... values) {
        Map<String,Object> row = new HashMap<>();
        for (int i = 0; i < values.length; i += 2) row.put((String) values[i], values[i + 1]);
        return row;
    }

    private static Map<String,Object> student(Long id, String name, String entryYear, String classCode) {
        return row("student_id", id, "student_no", "s" + id, "student_name", name,
                "entry_year", entryYear, "class_code", classCode, "status", "0", "del_flag", "0", "dept_id", 10L);
    }

    private static String currentEntryYear() {
        return String.valueOf(AcademicYearUtils.resolveAcademicStartYear(LocalDate.now()));
    }

    private static MockMultipartFile file(byte[] bytes) {
        return new MockMultipartFile("file", "members.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bytes);
    }

    private static byte[] workbook(String[] headers, String[]... rows) throws IOException {
        try (XSSFWorkbook book = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = book.createSheet("成员");
            Row header = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) header.createCell(i).setCellValue(headers[i]);
            for (int r = 0; r < rows.length; r++) {
                Row row = sheet.createRow(r + 1);
                for (int c = 0; c < rows[r].length; c++) row.createCell(c).setCellValue(rows[r][c]);
            }
            book.write(out);
            return out.toByteArray();
        }
    }
}
