package com.ruoyi.business.service;

import static org.junit.jupiter.api.Assertions.*;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.ruoyi.business.mapper.BizExtensionClassMapper;
import com.ruoyi.business.util.AcademicYearUtils;

/** 用真实 MyBatis XML + SQLite 验证候选筛选条件确实在 LIMIT 前执行。 */
class ExtensionClassMapperTest {
    private Path databaseFile;
    private DataSource dataSource;
    private SqlSessionFactory sqlSessionFactory;
    private int academicStartYear;

    @BeforeEach void setUp() throws Exception {
        academicStartYear = AcademicYearUtils.resolveAcademicStartYear(LocalDate.now());
        databaseFile = Files.createTempFile("extension-class-", ".db");
        dataSource = new UnpooledDataSource("org.sqlite.JDBC", "jdbc:sqlite:" + databaseFile.toAbsolutePath(), null, null);
        createSchema();
        Configuration configuration = new Configuration(new Environment("test", new JdbcTransactionFactory(), dataSource));
        String resource = "mapper/business/BizExtensionClassMapper.xml";
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource)) {
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        sqlSessionFactory = new SqlSessionFactoryBuilder().build(configuration);
    }

    @AfterEach void tearDown() throws Exception {
        Files.deleteIfExists(databaseFile);
    }

    @Test void candidatesApplyStageFilterBeforeLimit() throws Exception {
        seedUser(1L, 10L, "在读1", "0");
        for (int i = 0; i < 205; i++) seedStudent(100L + i, 1L, "s" + i, String.valueOf(academicStartYear), "1");
        seedUser(2L, 10L, "在读2", "0");
        seedStudent(900L, 2L, "s900", String.valueOf(academicStartYear), "2");
        seedUser(3L, 10L, "已毕业", "0");
        seedStudent(901L, 3L, "s901", String.valueOf(academicStartYear - 6), "1");
        seedUser(4L, 10L, "未来届", "0");
        seedStudent(902L, 4L, "s902", String.valueOf(academicStartYear + 1), "1");
        seedUser(5L, 10L, "停用", "1");
        seedStudent(903L, 5L, "s903", String.valueOf(academicStartYear), "1");

        try (SqlSession session = sqlSessionFactory.openSession()) {
            BizExtensionClassMapper mapper = session.getMapper(BizExtensionClassMapper.class);
            List<Map<String,Object>> rows = mapper.candidates(10L, "", null, null, primaryYears());
            assertEquals(201, rows.size());
            for (Map<String,Object> row : rows) {
                assertEquals(String.valueOf(academicStartYear), String.valueOf(row.get("entry_year")));
                assertNotEquals("已毕业", row.get("student_name"));
                assertNotEquals("未来届", row.get("student_name"));
                assertNotEquals("停用", row.get("student_name"));
            }
        }
    }

    @Test void candidatesApplyGradeAndClassFiltersBeforeLimit() throws Exception {
        seedUser(1L, 10L, "在读1", "0");
        for (int i = 0; i < 205; i++) seedStudent(100L + i, 1L, "s" + i, String.valueOf(academicStartYear), "1");
        seedUser(2L, 10L, "目标班学生", "0");
        seedStudent(900L, 2L, "s900", String.valueOf(academicStartYear), "2");

        try (SqlSession session = sqlSessionFactory.openSession()) {
            BizExtensionClassMapper mapper = session.getMapper(BizExtensionClassMapper.class);
            List<Map<String,Object>> rows = mapper.candidates(10L, "", String.valueOf(academicStartYear), "2", primaryYears());
            assertEquals(1, rows.size());
            assertEquals("目标班学生", rows.get(0).get("student_name"));
        }
    }

    @Test void candidatesExcludeLegacyCarrierClasses() throws Exception {
        seedUser(1L, 10L, "历史账号", "0");
        seedStudent(100L, 1L, "s100", String.valueOf(academicStartYear), "1");
        seedUser(2L, 10L, "正常学生", "0");
        seedStudent(101L, 2L, "s101", String.valueOf(academicStartYear), "2");
        seedCarrier(10L, String.valueOf(academicStartYear), "1");

        try (SqlSession session = sqlSessionFactory.openSession()) {
            BizExtensionClassMapper mapper = session.getMapper(BizExtensionClassMapper.class);
            List<Map<String,Object>> rows = mapper.candidates(10L, "", null, null, primaryYears());
            assertEquals(1, rows.size());
            assertEquals("正常学生", rows.get(0).get("student_name"));
        }
    }

    @Test void enrolledClassesOnlyReturnsActiveStageRowsAndSkipsCarriers() throws Exception {
        seedUser(1L, 10L, "在读1", "0");
        seedStudent(100L, 1L, "s100", String.valueOf(academicStartYear), "1");
        seedUser(2L, 10L, "在读2", "0");
        seedStudent(101L, 2L, "s101", String.valueOf(academicStartYear - 1), "1");
        seedUser(3L, 10L, "停用", "1");
        seedStudent(102L, 3L, "s102", String.valueOf(academicStartYear), "2");
        seedUser(4L, 10L, "历史账号", "0");
        seedStudent(103L, 4L, "s103", String.valueOf(academicStartYear), "3");
        seedCarrier(10L, String.valueOf(academicStartYear), "3");

        try (SqlSession session = sqlSessionFactory.openSession()) {
            BizExtensionClassMapper mapper = session.getMapper(BizExtensionClassMapper.class);
            List<Map<String,Object>> rows = mapper.enrolledClasses(10L, primaryYears());
            assertEquals(2, rows.size());
            assertEquals(String.valueOf(academicStartYear), rows.get(0).get("entry_year"));
            assertEquals("1", rows.get(0).get("class_code"));
            assertEquals(String.valueOf(academicStartYear - 1), rows.get(1).get("entry_year"));
            assertEquals("1", rows.get(1).get("class_code"));
        }
    }

    @Test void matchStudentsIsScopedToSchoolAndKeepsAmbiguity() throws Exception {
        seedUser(1L, 10L, "张三", "0");
        seedStudent(100L, 1L, "s100", String.valueOf(academicStartYear), "1");
        seedUser(2L, 10L, "张三", "0");
        seedStudent(101L, 2L, "s101", String.valueOf(academicStartYear), "1");
        seedUser(3L, 11L, "张三", "0");
        seedStudent(102L, 3L, "s102", String.valueOf(academicStartYear), "1");

        try (SqlSession session = sqlSessionFactory.openSession()) {
            BizExtensionClassMapper mapper = session.getMapper(BizExtensionClassMapper.class);
            List<Map<String,Object>> rows = mapper.matchStudents(10L,
                    Collections.singleton(String.valueOf(academicStartYear)), Collections.singleton("1"));
            assertEquals(2, rows.size());
            for (Map<String,Object> row : rows) assertEquals(10L, ((Number) row.get("dept_id")).longValue());
        }
    }

    @Test void matchStudentsReturnsClassCandidatesWithoutNameFilter() throws Exception {
        seedUser(1L, 10L, "21刘洋", "0");
        seedStudent(100L, 1L, "s100", String.valueOf(academicStartYear), "1");
        seedUser(2L, 10L, "12 赖林乐", "0");
        seedStudent(101L, 2L, "s101", String.valueOf(academicStartYear), "1");

        try (SqlSession session = sqlSessionFactory.openSession()) {
            BizExtensionClassMapper mapper = session.getMapper(BizExtensionClassMapper.class);
            List<Map<String,Object>> rows = mapper.matchStudents(10L,
                    Collections.singleton(String.valueOf(academicStartYear)), Collections.singleton("1"));
            // 姓名归一化由服务层完成；SQL 只负责缩小到本校同年级同班。
            assertEquals(2, rows.size());
            List<String> names = new ArrayList<>();
            for (Map<String,Object> row : rows) names.add(String.valueOf(row.get("student_name")));
            assertTrue(names.contains("21刘洋"));
            assertTrue(names.contains("12 赖林乐"));
        }
    }

    @Test void membersPreferDisplayNameAndExposeLoginAccount() throws Exception {
        seedUser(1L, 10L, "21刘洋", "0");
        seedStudent(100L, 1L, "s100", String.valueOf(academicStartYear), "1");
        seedMembership(1L, 100L, "刘洋");

        try (SqlSession session = sqlSessionFactory.openSession()) {
            BizExtensionClassMapper mapper = session.getMapper(BizExtensionClassMapper.class);
            List<Map<String,Object>> rows = mapper.members(1L);
            assertEquals(1, rows.size());
            assertEquals("刘洋", rows.get(0).get("student_name"));
            assertEquals("刘洋", rows.get(0).get("display_name"));
            assertEquals("21刘洋", rows.get(0).get("original_name"));
            assertEquals("u1", rows.get(0).get("user_name"));
        }
    }

    @Test void membershipsReturnsRawOwnershipForImportReport() throws Exception {
        seedUser(1L, 10L, "张三", "0");
        seedStudent(100L, 1L, "s100", String.valueOf(academicStartYear), "1");
        seedCarrier(10L, String.valueOf(academicStartYear), "51");
        seedMembership(1L, 100L);
        try (SqlSession session = sqlSessionFactory.openSession()) {
            BizExtensionClassMapper mapper = session.getMapper(BizExtensionClassMapper.class);
            List<Map<String,Object>> rows = mapper.memberships(Collections.singletonList(100L));
            assertEquals(1, rows.size());
            assertEquals("测试拓展班", rows.get(0).get("class_name"));
            assertEquals(1L, ((Number) rows.get(0).get("extension_class_id")).longValue());
        }
    }

    @Test void rosterExposesLoginAccountGradeSourceAndDisplayName() throws Exception {
        seedUser(1L, 10L, "21刘洋", "0");
        seedStudent(100L, 1L, "s100", String.valueOf(academicStartYear), "1");
        seedMembership(1L, 100L, "刘洋");
        seedLessonMember(8L, 100L);
        seedCheckin(8L, 100L, "2026-11-17 15:50:00");

        try (SqlSession session = sqlSessionFactory.openSession()) {
            BizExtensionClassMapper mapper = session.getMapper(BizExtensionClassMapper.class);
            List<Map<String,Object>> rows = mapper.roster(8L);
            assertEquals(1, rows.size());
            assertEquals("u1", rows.get(0).get("user_name"));
            assertEquals("刘洋", rows.get(0).get("student_name"));
            assertEquals("刘洋", rows.get(0).get("display_name"));
            assertEquals("21刘洋", rows.get(0).get("original_name"));
            assertEquals(String.valueOf(academicStartYear), rows.get(0).get("entry_year"));
            assertEquals("1", rows.get(0).get("class_code"));
            assertEquals(7, ((Number) rows.get(0).get("seat_no")).intValue());
            assertEquals("2026-11-17 15:50:00", rows.get(0).get("checkin_time"));
        }
    }

    private List<String> primaryYears() {
        List<String> years = new ArrayList<>();
        for (int year = academicStartYear - 5; year <= academicStartYear; year++) years.add(String.valueOf(year));
        return years;
    }

    private void createSchema() throws Exception {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("create table sys_dept (dept_id integer primary key, school_type text)");
            statement.execute("create table sys_user (user_id integer primary key, dept_id integer, user_name text, nick_name text, status text, del_flag text)");
            statement.execute("create table biz_student (student_id integer primary key, user_id integer, student_no text, entry_year text, class_code text)");
            statement.execute("create table biz_extension_class (extension_class_id integer primary key autoincrement, dept_id integer, entry_year text, class_code text, class_name text, owner_user_id integer, status text, legacy_flag integer)");
            statement.execute("create table biz_extension_class_member (member_id integer primary key autoincrement, extension_class_id integer, student_id integer, dept_id integer, display_name text, seat_no integer, join_time text)");
            statement.execute("create table biz_extension_lesson_member (lesson_id integer, student_id integer, dept_id integer, create_time text)");
            statement.execute("create table biz_lesson_checkin (lesson_id integer, student_id integer, checkin_time text)");
            statement.execute("insert into sys_dept (dept_id, school_type) values (10, '1'), (11, '1')");
        }
    }

    private void seedUser(Long userId, Long deptId, String name, String status) throws Exception {
        try (Connection connection = dataSource.getConnection(); PreparedStatement statement = connection.prepareStatement(
                "insert into sys_user (user_id, dept_id, user_name, nick_name, status, del_flag) values (?, ?, ?, ?, ?, '0')")) {
            statement.setLong(1, userId); statement.setLong(2, deptId); statement.setString(3, "u" + userId);
            statement.setString(4, name); statement.setString(5, status);
            statement.executeUpdate();
        }
    }

    private void seedStudent(Long studentId, Long userId, String studentNo, String entryYear, String classCode) throws Exception {
        try (Connection connection = dataSource.getConnection(); PreparedStatement statement = connection.prepareStatement(
                "insert into biz_student (student_id, user_id, student_no, entry_year, class_code) values (?, ?, ?, ?, ?)")) {
            statement.setLong(1, studentId); statement.setLong(2, userId); statement.setString(3, studentNo);
            statement.setString(4, entryYear); statement.setString(5, classCode);
            statement.executeUpdate();
        }
    }

    private void seedCarrier(Long deptId, String entryYear, String classCode) throws Exception {
        try (Connection connection = dataSource.getConnection(); PreparedStatement statement = connection.prepareStatement(
                "insert into biz_extension_class (dept_id, entry_year, class_code, class_name, owner_user_id, status, legacy_flag) values (?, ?, ?, '测试拓展班', 1, 'ACTIVE', 0)")) {
            statement.setLong(1, deptId); statement.setString(2, entryYear); statement.setString(3, classCode);
            statement.executeUpdate();
        }
    }

    private void seedMembership(Long classId, Long studentId) throws Exception {
        seedMembership(classId, studentId, null);
    }

    private void seedMembership(Long classId, Long studentId, String displayName) throws Exception {
        try (Connection connection = dataSource.getConnection(); PreparedStatement statement = connection.prepareStatement(
                "insert into biz_extension_class_member (extension_class_id, student_id, dept_id, display_name, seat_no) values (?, ?, 10, ?, 7)")) {
            statement.setLong(1, classId); statement.setLong(2, studentId); statement.setString(3, displayName);
            statement.executeUpdate();
        }
    }

    private void seedLessonMember(Long lessonId, Long studentId) throws Exception {
        try (Connection connection = dataSource.getConnection(); PreparedStatement statement = connection.prepareStatement(
                "insert into biz_extension_lesson_member (lesson_id, student_id, dept_id, create_time) values (?, ?, 10, '2026-11-17 15:45:00')")) {
            statement.setLong(1, lessonId); statement.setLong(2, studentId);
            statement.executeUpdate();
        }
    }

    private void seedCheckin(Long lessonId, Long studentId, String checkinTime) throws Exception {
        try (Connection connection = dataSource.getConnection(); PreparedStatement statement = connection.prepareStatement(
                "insert into biz_lesson_checkin (lesson_id, student_id, checkin_time) values (?, ?, ?)")) {
            statement.setLong(1, lessonId); statement.setLong(2, studentId); statement.setString(3, checkinTime);
            statement.executeUpdate();
        }
    }
}
