package com.ruoyi.business.service;

import java.util.*;
import java.time.LocalDate;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import com.ruoyi.business.domain.BizStudent;
import com.ruoyi.business.mapper.*;
import com.ruoyi.business.util.AcademicYearUtils;
import com.ruoyi.common.core.domain.entity.*;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.system.mapper.SysDeptMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ExtensionClassServiceTest {
    ExtensionClassService service;
    BizExtensionClassMapper mapper;
    BizStudentMapper students;
    SysDeptMapper depts;
    Map<String,Object> group;
    static Map<String,Object> row(Object... values) {
        Map<String,Object> row=new HashMap<>();
        for(int i=0;i<values.length;i+=2) row.put((String)values[i],values[i+1]);
        return row;
    }
    void login(Long userId,Long deptId,String role) {
        SysUser user=new SysUser(); user.setUserId(userId); user.setDeptId(deptId); user.setUserName("test");
        SysRole r=new SysRole(); r.setRoleKey(role); user.setRoles(Collections.singletonList(r));
        LoginUser login=new LoginUser(userId,deptId,user,Collections.emptySet());
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(login,null,Collections.emptyList()));
    }
    @BeforeEach void setup() {
        service=new ExtensionClassService(); mapper=mock(BizExtensionClassMapper.class); students=mock(BizStudentMapper.class);
        ReflectionTestUtils.setField(service,"mapper",mapper); ReflectionTestUtils.setField(service,"studentMapper",students);
        depts=mock(SysDeptMapper.class); ReflectionTestUtils.setField(service,"deptMapper",depts);
        SysDept school=new SysDept(); school.setSchoolType("1"); when(depts.selectDeptById(10L)).thenReturn(school);
        group=row("extension_class_id",3L,"dept_id",10L,"owner_user_id",20L,"status","ACTIVE","legacy_flag",0);
        when(mapper.find(3L)).thenReturn(group);
        login(20L,10L,"teacher");
    }
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }
    @Test void ownerCanManage() { assertSame(group,service.authorized(3L,true)); }
    @Test void otherTeacherRejected() { login(21L,10L,"teacher"); assertThrows(ServiceException.class,()->service.authorized(3L,true)); }
    @Test void differentSchoolAdminRejected() { login(1L,11L,"admin"); assertThrows(ServiceException.class,()->service.authorized(3L,true)); }
    @Test void schoolAdminCanManage() { login(1L,10L,"admin"); assertSame(group,service.authorized(3L,true)); }
    @Test void researcherRejected() { login(22L,10L,"researcher"); assertThrows(ServiceException.class,()->service.classes()); }
    void loginRoles(Long userId,Long deptId,String... roles) {
        SysUser user=new SysUser(); user.setUserId(userId); user.setDeptId(deptId); user.setUserName("test");
        List<SysRole> list=new ArrayList<>();
        for (String role : roles) { SysRole r=new SysRole(); r.setRoleKey(role); list.add(r); }
        user.setRoles(list);
        LoginUser login=new LoginUser(userId,deptId,user,Collections.emptySet());
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(login,null,Collections.emptyList()));
    }
    @Test void dualRoleTeacherCanManageOwnClass() {
        loginRoles(20L,10L,"teacher","researcher");
        assertSame(group,service.authorized(3L,true));
    }
    @Test void dualRoleTeacherCanCreateOwnClassEvenIfExcludedFromCandidates() {
        loginRoles(20L,10L,"teacher","researcher");
        when(mapper.teacher(10L,20L)).thenReturn(0);   // 候选排除仍然生效：双角色不在负责人下拉里
        when(mapper.insert(anyMap())).thenAnswer(inv -> {
            ((Map<String,Object>) inv.getArgument(0)).put("extensionClassId",3L);
            return 1;
        });
        Map<String,Object> request=new HashMap<>(); request.put("className","周五拓展班");
        assertSame(group,service.create(request));
        verify(mapper).insert(anyMap());
    }
    @Test void adminCannotPickDualRoleTeacherAsOwner() {
        login(1L,10L,"admin");
        when(mapper.teacher(10L,30L)).thenReturn(0);
        Map<String,Object> request=new HashMap<>(); request.put("className","x"); request.put("ownerUserId",30L);
        assertThrows(ServiceException.class,()->service.create(request));
        verify(mapper,never()).insert(anyMap());
    }
    @Test void archivedIsReadOnly() { group.put("status","ARCHIVED"); assertSame(group,service.authorized(3L,false)); assertThrows(ServiceException.class,()->service.authorized(3L,true)); }
    @Test void legacyIsReadOnlyEvenIfStatusInvalidlyActive() { group.put("legacy_flag",1); assertThrows(ServiceException.class,()->service.authorized(3L,true)); }
    @Test void archiveReleasesMembersButNeverDeletesLessonSnapshots() {
        when(mapper.members(3L)).thenReturn(Collections.singletonList(row("student_id",9L)));
        service.archive(3L); verify(mapper).resetSpace(9L); verify(mapper).archive(3L); verify(mapper).clearMembers(3L);
    }
    @Test void crossSchoolStudentIsRejectedBeforeInsert() {
        when(mapper.lockStudent(9L)).thenReturn(row("dept_id",11L,"status","0","del_flag","0"));
        assertThrows(ServiceException.class,()->service.add(3L,Collections.singletonList(9L)));
        verify(mapper,never()).addMember(anyMap());
    }
    @Test void emptyMembershipBatchRejected() { assertThrows(ServiceException.class,()->service.add(3L,Collections.emptyList())); }
    @Test void newMemberGetsPublishedPlanRosterButNotExistingLessonSnapshot() {
        SysDept dept=new SysDept(); dept.setSchoolType("1"); when(depts.selectDeptById(10L)).thenReturn(dept);
        when(mapper.lockStudent(9L)).thenReturn(row("dept_id",10L,"status","0","del_flag","0","entry_year",String.valueOf(java.time.LocalDate.now().getYear()),"class_code","1"));
        when(mapper.carrier(anyLong(),anyString(),anyString())).thenReturn(null);
        when(mapper.membership(9L)).thenReturn(null);
        service.add(3L,Collections.singletonList(9L));
        verify(mapper).joinPublishedPlans(3L,9L);
        verify(mapper,never()).snapshot(anyLong(),anyLong());
    }
    @Test void extensionCheckinRequiresCurrentLessonAndFrozenRoster() {
        BizStudent student=new BizStudent(); student.setStudentId(9L); student.setDeptId(10L);
        when(mapper.lesson(8L)).thenReturn(row("lesson_scope","extension","extension_class_id",3L));
        when(mapper.lockMembership(9L)).thenReturn(group);
        when(mapper.currentLessonForUpdate(3L)).thenReturn(row("lesson_id",8L));
        when(mapper.inSnapshot(8L,9L)).thenReturn(1);
        assertTrue(service.extensionCheckin(student,8L));
        when(mapper.inSnapshot(8L,9L)).thenReturn(0);
        assertThrows(ServiceException.class,()->service.extensionCheckin(student,8L));
    }
    @Test void removedMemberCannotCheckinEvenWithSnapshot() {
        BizStudent student=new BizStudent(); student.setStudentId(9L); student.setDeptId(10L);
        when(mapper.lesson(8L)).thenReturn(row("lesson_scope","extension","extension_class_id",3L));
        when(mapper.currentLessonForUpdate(3L)).thenReturn(row("lesson_id",8L));
        when(mapper.inSnapshot(8L,9L)).thenReturn(1);
        assertThrows(ServiceException.class,()->service.extensionCheckin(student,8L));
    }
    @Test void replacedLessonCannotCheckin() {
        BizStudent student=new BizStudent(); student.setStudentId(9L); student.setDeptId(10L);
        when(mapper.lesson(8L)).thenReturn(row("lesson_scope","extension","extension_class_id",3L));
        when(mapper.lockMembership(9L)).thenReturn(group);
        when(mapper.currentLessonForUpdate(3L)).thenReturn(row("lesson_id",12L));
        assertThrows(ServiceException.class,()->service.extensionCheckin(student,8L));
    }
    @Test void legacyCannotCheckin() {
        when(mapper.lesson(8L)).thenReturn(row("lesson_scope","legacy"));
        assertThrows(ServiceException.class,()->service.extensionCheckin(new BizStudent(),8L));
    }
    @Test void regularUsesExistingCheckinRules() {
        when(mapper.lesson(8L)).thenReturn(row("lesson_scope","regular"));
        assertFalse(service.extensionCheckin(new BizStudent(),8L));
    }
    @Test void lessonRosterCannotBeReadFromAnotherGroup() {
        when(mapper.lesson(8L)).thenReturn(row("extension_class_id",4L));
        assertThrows(ServiceException.class,()->service.roster(3L,8L));
        verify(mapper,never()).roster(8L);
    }
    @Test void candidatesCapAtLimitAndReportTruncationWithoutPerRowDeptLookup() {
        List<Map<String,Object>> rows=new ArrayList<>();
        for(int i=0;i<201;i++) rows.add(row("student_id",(long)i,"student_no","s"+i,"student_name","n"+i,
                "entry_year","2025","class_code","1","dept_id",10L,"school_type","1"));
        when(mapper.candidates(eq(10L),eq(""),isNull(),isNull(),anyList())).thenReturn(rows);
        Map<String,Object> result=service.candidates("");
        assertEquals(200,((List<?>)result.get("items")).size());
        assertEquals(Boolean.TRUE,result.get("truncated"));
        // 学校类型只查一次用于确定在读入学年份，不能在 LIMIT 后逐行过滤。
        verify(depts,times(1)).selectDeptById(10L);
    }
    @Test void candidatesWithinLimitAreNotMarkedTruncated() {
        when(mapper.candidates(eq(10L),eq("张三"),isNull(),isNull(),anyList())).thenReturn(new ArrayList<>(Collections.singletonList(
                row("student_id",1L,"student_no","s1","student_name","张三","entry_year","2025",
                        "class_code","1","dept_id",10L,"school_type","1"))));
        Map<String,Object> result=service.candidates("张三");
        assertEquals(1,((List<?>)result.get("items")).size());
        assertEquals(Boolean.FALSE,result.get("truncated"));
    }
    @Test void candidatesPassGradeAndClassFiltersToSqlBeforeLimit() {
        when(mapper.candidates(eq(10L),eq(""),eq("2024"),eq("03"),anyList())).thenReturn(Collections.emptyList());
        service.candidates("","2024","03");
        verify(mapper).candidates(eq(10L),eq(""),eq("2024"),eq("03"),anyList());
    }
    @Test void candidateFiltersExposeGradeLabelsAndClassOptions() {
        String currentYear=String.valueOf(AcademicYearUtils.resolveAcademicStartYear(LocalDate.now()));
        String previousYear=String.valueOf(Integer.parseInt(currentYear)-1);
        when(mapper.enrolledClasses(eq(10L),anyList())).thenReturn(Arrays.asList(
                row("entry_year",currentYear,"class_code","2"),row("entry_year",currentYear,"class_code","1"),
                row("entry_year",previousYear,"class_code","3")));
        Map<String,Object> filters=service.candidateFilters();
        List<Map<String,Object>> years=(List<Map<String,Object>>)filters.get("entryYears");
        assertEquals(2,years.size());
        assertEquals(currentYear,years.get(0).get("value"));
        assertEquals(currentYear+"级（"+AcademicYearUtils.resolveGradeName(currentYear,"1",LocalDate.now())+"）",years.get(0).get("label"));
        assertEquals(Arrays.asList("1","2","3"),filters.get("classCodes"));
        assertEquals(Arrays.asList("1","2"),((Map<String,List<String>>)filters.get("classesByEntryYear")).get(currentYear));
    }
    @Test void candidateFiltersExplainMissingSchoolStageInsteadOfGuessing() {
        when(depts.selectDeptById(10L)).thenReturn(new SysDept());
        Map<String,Object> filters=service.candidateFilters();
        assertEquals(Boolean.FALSE,filters.get("valid"));
        assertTrue(String.valueOf(filters.get("message")).contains("学段"));
        verify(mapper,never()).enrolledClasses(anyLong(),anyList());
        assertThrows(ServiceException.class,()->service.candidates(""));
    }
    @Test void summaryUsesTheSameSnapshotAsTheRoster() {
        when(mapper.currentLesson(3L)).thenReturn(row("lesson_id",8L));
        when(mapper.roster(8L)).thenReturn(Arrays.asList(row("checkin_time",new Date()),row("student_id",10L)));
        when(mapper.members(3L)).thenReturn(Collections.emptyList());
        Map<String,Object> dashboard=service.dashboard(3L);
        assertEquals(2,dashboard.get("total")); assertEquals(1L,dashboard.get("checkedIn"));
    }
    @Test void membersExposeLoginAccountAndGradeClass() {
        String year=String.valueOf(AcademicYearUtils.resolveAcademicStartYear(LocalDate.now()));
        when(mapper.members(3L)).thenReturn(Collections.singletonList(row(
                "student_id",9L,"student_no","01","entry_year",year,"class_code","4","user_name","2023710121",
                "student_name","小明","display_name","小四","original_name","21小明")));
        List<Map<String,Object>> rows=service.members(3L);
        String gradeName=AcademicYearUtils.resolveGradeName(year,"1",LocalDate.now());
        assertEquals("2023710121",rows.get(0).get("user_name"));
        assertEquals("小四",rows.get(0).get("display_name"));
        assertEquals("21小明",rows.get(0).get("original_name"));
        assertEquals(gradeName,rows.get(0).get("grade_name"));
        assertEquals(gradeName+"4班",rows.get(0).get("class_label"));
        // 学校类型每次请求只取一次，不能逐行查库。
        verify(depts,times(1)).selectDeptById(10L);
    }
    @Test void memberGradeFallsBackToEntryYearWhenSchoolTypeMissing() {
        when(depts.selectDeptById(10L)).thenReturn(new SysDept());
        when(mapper.members(3L)).thenReturn(Collections.singletonList(row("student_id",9L,
                "entry_year","2021","class_code","50")));
        Map<String,Object> member=service.members(3L).get(0);
        assertEquals("",member.get("grade_name"));
        assertEquals("2021级50班",member.get("class_label"));
    }
    @Test void candidateRowsUseTheirOwnSchoolType() {
        String year=String.valueOf(AcademicYearUtils.resolveAcademicStartYear(LocalDate.now()));
        when(mapper.candidates(eq(10L),eq(""),isNull(),isNull(),anyList())).thenReturn(new ArrayList<>(Collections.singletonList(
                row("student_id",1L,"entry_year",year,"class_code","2","school_type","1","user_name","u1"))));
        Map<String,Object> row=(Map<String,Object>)((List<?>)service.candidates("").get("items")).get(0);
        assertEquals(AcademicYearUtils.resolveGradeName(year,"1",LocalDate.now()),row.get("grade_name"));
        assertEquals(row.get("grade_name")+"2班",row.get("class_label"));
        assertEquals("u1",row.get("user_name"));
    }
    @Test void renameMemberTrimsValueAndClearsWithNull() {
        when(mapper.updateDisplayName(3L,9L,"小四")).thenReturn(1);
        when(mapper.updateDisplayName(3L,9L,null)).thenReturn(1);
        service.renameMember(3L,9L," 小四 ");
        service.renameMember(3L,9L,"   ");
        verify(mapper).updateDisplayName(3L,9L,"小四");
        verify(mapper).updateDisplayName(3L,9L,null);
    }
    @Test void renameMemberRejectsTooLongNameOrNonMember() {
        String tooLong=new String(new char[31]).replace('\0','名');
        assertThrows(ServiceException.class,()->service.renameMember(3L,9L,tooLong));
        when(mapper.updateDisplayName(3L,9L,"小四")).thenReturn(0);
        assertThrows(ServiceException.class,()->service.renameMember(3L,9L,"小四"));
    }
    @Test void newMemberTakesNextSeatNumber() {
        SysDept dept=new SysDept(); dept.setSchoolType("1"); when(depts.selectDeptById(10L)).thenReturn(dept);
        when(mapper.lockStudent(9L)).thenReturn(row("dept_id",10L,"status","0","del_flag","0","entry_year",String.valueOf(LocalDate.now().getYear()),"class_code","1"));
        when(mapper.carrier(anyLong(),anyString(),anyString())).thenReturn(null);
        when(mapper.membership(9L)).thenReturn(null);
        when(mapper.maxSeatNo(3L)).thenReturn(30);
        service.add(3L,Collections.singletonList(9L));
        ArgumentCaptor<Map<String,Object>> captor=ArgumentCaptor.forClass(Map.class);
        verify(mapper).addMember(captor.capture());
        assertEquals(31,captor.getValue().get("seatNo"));
    }
    @Test void renameSeatRejectsInvalidDuplicateOrNonMember() {
        assertThrows(ServiceException.class,()->service.renameSeat(3L,9L,null));
        assertThrows(ServiceException.class,()->service.renameSeat(3L,9L,0));
        assertThrows(ServiceException.class,()->service.renameSeat(3L,9L,1000));
        when(mapper.countSeatNo(3L,9L,5)).thenReturn(1);
        assertThrows(ServiceException.class,()->service.renameSeat(3L,9L,5));
        when(mapper.countSeatNo(3L,9L,6)).thenReturn(0);
        when(mapper.updateSeatNo(3L,9L,6)).thenReturn(0);
        assertThrows(ServiceException.class,()->service.renameSeat(3L,9L,6));
    }
    @Test void renameSeatUpdatesWithinClass() {
        when(mapper.updateSeatNo(3L,9L,7)).thenReturn(1);
        service.renameSeat(3L,9L,7);
        verify(mapper).updateSeatNo(3L,9L,7);
    }
    @Test void addLessonMembersOnlyAcceptsCurrentExtensionLessonAndActiveMembers() {
        when(mapper.lesson(8L)).thenReturn(row("lesson_id",8L,"lesson_scope","extension","extension_class_id",3L));
        when(mapper.currentLesson(3L)).thenReturn(row("lesson_id",8L));
        when(mapper.members(3L)).thenReturn(Arrays.asList(row("student_id",9L,"dept_id",10L),
                row("student_id",10L,"dept_id",10L)));
        when(mapper.addLessonMember(8L,9L,10L)).thenReturn(1);
        when(mapper.addLessonMember(8L,10L,10L)).thenReturn(0);
        Map<String,Object> result=service.addLessonMembers(3L,8L,Arrays.asList(9L,10L,9L));
        assertEquals(1,result.get("added"));
        verify(mapper).clearInactiveMembers();
        verify(mapper).addLessonMember(8L,9L,10L);
        verify(mapper).addLessonMember(8L,10L,10L);
    }
    @Test void addLessonMembersRejectsNonCurrentOrHistoricLesson() {
        when(mapper.lesson(8L)).thenReturn(row("lesson_id",8L,"lesson_scope","extension","extension_class_id",3L));
        when(mapper.currentLesson(3L)).thenReturn(row("lesson_id",12L));
        assertThrows(ServiceException.class,()->service.addLessonMembers(3L,8L,Collections.singletonList(9L)));
        when(mapper.lesson(8L)).thenReturn(row("lesson_id",8L,"lesson_scope","legacy","extension_class_id",3L));
        assertThrows(ServiceException.class,()->service.addLessonMembers(3L,8L,Collections.singletonList(9L)));
        verify(mapper,never()).addLessonMember(anyLong(),anyLong(),anyLong());
    }
    @Test void addLessonMembersRejectsStudentOutsideActiveRoster() {
        when(mapper.lesson(8L)).thenReturn(row("lesson_id",8L,"lesson_scope","extension","extension_class_id",3L));
        when(mapper.currentLesson(3L)).thenReturn(row("lesson_id",8L));
        when(mapper.members(3L)).thenReturn(Collections.singletonList(row("student_id",9L,"dept_id",10L)));
        assertThrows(ServiceException.class,()->service.addLessonMembers(3L,8L,Collections.singletonList(10L)));
        verify(mapper,never()).addLessonMember(anyLong(),anyLong(),anyLong());
    }
    @Test void dashboardListsActiveMembersMissingFromCurrentLessonSnapshot() {
        String year=String.valueOf(AcademicYearUtils.resolveAcademicStartYear(LocalDate.now()));
        when(mapper.currentLesson(3L)).thenReturn(row("lesson_id",8L));
        when(mapper.roster(8L)).thenReturn(Collections.singletonList(row("student_id",9L,
                "entry_year",year,"class_code","1","checkin_time",new Date())));
        when(mapper.members(3L)).thenReturn(Arrays.asList(
                row("student_id",9L,"entry_year",year,"class_code","1","user_name","u9"),
                row("student_id",10L,"entry_year",year,"class_code","1","user_name","u10")));
        Map<String,Object> dashboard=service.dashboard(3L);
        List<Map<String,Object>> absent=(List<Map<String,Object>>)dashboard.get("absentMembers");
        assertEquals(1,absent.size());
        assertEquals(10L,absent.get(0).get("student_id"));
        assertEquals("u10",absent.get(0).get("user_name"));
        assertNotNull(absent.get(0).get("grade_name"));
        assertNotNull(absent.get(0).get("class_label"));
        assertNull(absent.get(0).get("checkin_time"));
    }
    @Test void dashboardWithoutCurrentLessonHasNoAbsentMembers() {
        when(mapper.currentLesson(3L)).thenReturn(null);
        Map<String,Object> dashboard=service.dashboard(3L);
        assertTrue(((List<?>)dashboard.get("absentMembers")).isEmpty());
        verify(mapper,never()).members(anyLong());
    }
}
