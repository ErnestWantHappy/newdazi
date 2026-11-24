package com.ruoyi.business.mapper;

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

import javax.sql.DataSource;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 用真实 MyBatis XML 与 SQLite 固定课程删除时推进历史的清理行为。
 * <p>
 * 生产库 biz_lesson_assignment_history.next_lesson_id 建表即为 NOT NULL，
 * 原逻辑把它置 NULL 会抛 Column cannot be null，导致所有被课堂推进过的课程都删不掉。
 */
class PurgeMapperAssignmentHistoryTest
{
    private Path databaseFile;
    private SqlSessionFactory sqlSessionFactory;

    @BeforeEach
    void setUp() throws Exception
    {
        databaseFile = Files.createTempFile("purge-assignment-history-", ".db");
        DataSource dataSource = new UnpooledDataSource("org.sqlite.JDBC",
                "jdbc:sqlite:" + databaseFile.toAbsolutePath(), null, null);
        createSchema(dataSource);

        Configuration configuration = new Configuration(new Environment(
                "test", new JdbcTransactionFactory(), dataSource));
        String resource = "mapper/business/PurgeMapper.xml";
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        sqlSessionFactory = new SqlSessionFactoryBuilder().build(configuration);
    }

    @AfterEach
    void tearDown() throws Exception
    {
        Files.deleteIfExists(databaseFile);
    }

    @Test
    void deletingAdvancedLessonRemovesBothEndsOfHistoryWithoutNullingNextLesson() throws Exception
    {
        try (SqlSession session = sqlSessionFactory.openSession())
        {
            PurgeMapper mapper = session.getMapper(PurgeMapper.class);
            // 删除 991066：它既是 990846 的下一课（被推进到），自己也推进到了 990300。
            int byNext = mapper.deleteAssignmentHistoryRowsByNextLessonIds(Collections.singletonList(991066L));
            int byLesson = mapper.deleteAssignmentHistoryRowsByLessons(Collections.singletonList(991066L));
            session.commit();

            assertEquals(2, byNext);
            assertEquals(1, byLesson);
        }

        // 其他课程之间的推进记录不受影响，且没有留下 next_lesson_id 为 NULL 的行。
        try (Connection connection = sqlSessionFactory.openSession().getConnection();
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(
                     "select history_id, lesson_id, next_lesson_id from biz_lesson_assignment_history order by history_id"))
        {
            assertTrue(rows.next());
            assertEquals(4, rows.getLong("history_id"));
            assertEquals(990100L, rows.getLong("lesson_id"));
            assertEquals(990200L, rows.getLong("next_lesson_id"));
            assertTrue(!rows.next());
        }
    }

    @Test
    void nextLessonIdStaysNotNullWhenDeletingLessonNotReferencedAsNext() throws Exception
    {
        try (SqlSession session = sqlSessionFactory.openSession())
        {
            PurgeMapper mapper = session.getMapper(PurgeMapper.class);
            // 990500 从未被推进过：两个方向都删 0 行，表里不会出现 NULL。
            assertEquals(0, mapper.deleteAssignmentHistoryRowsByNextLessonIds(Collections.singletonList(990500L)));
            assertEquals(0, mapper.deleteAssignmentHistoryRowsByLessons(Collections.singletonList(990500L)));
            session.commit();
        }

        try (Connection connection = sqlSessionFactory.openSession().getConnection();
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(
                     "select count(*) from biz_lesson_assignment_history where next_lesson_id is null"))
        {
            assertTrue(rows.next());
            assertEquals(0, rows.getLong(1));
        }
    }

    private void createSchema(DataSource dataSource) throws Exception
    {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement())
        {
            // 列约束与 130 正式库一致：lesson_id / next_lesson_id 均为 NOT NULL。
            statement.execute("create table biz_lesson_assignment_history ("
                    + "history_id integer primary key autoincrement,"
                    + "assignment_id integer not null,"
                    + "lesson_id integer not null,"
                    + "next_lesson_id integer not null,"
                    + "entry_year text not null,"
                    + "class_code text not null,"
                    + "dept_id integer not null,"
                    + "assigner_id integer, assigned_time text,"
                    + "advanced_by integer, advance_source text not null, advanced_time text not null)");
            statement.execute("insert into biz_lesson_assignment_history"
                    + " (assignment_id, lesson_id, next_lesson_id, entry_year, class_code, dept_id,"
                    + "  assigner_id, assigned_time, advanced_by, advance_source, advanced_time)"
                    + " values (1, 990846, 991066, '2021', '3', 139, 104, null, 104, 'AUTO', '2026-11-16 17:35:00')");
            statement.execute("insert into biz_lesson_assignment_history"
                    + " (assignment_id, lesson_id, next_lesson_id, entry_year, class_code, dept_id,"
                    + "  assigner_id, assigned_time, advanced_by, advance_source, advanced_time)"
                    + " values (1, 990846, 991066, '2021', '3', 139, 104, null, 104, 'AUTO', '2026-11-18 16:10:00')");
            statement.execute("insert into biz_lesson_assignment_history"
                    + " (assignment_id, lesson_id, next_lesson_id, entry_year, class_code, dept_id,"
                    + "  assigner_id, assigned_time, advanced_by, advance_source, advanced_time)"
                    + " values (2, 991066, 990300, '2021', '3', 139, 104, null, 104, 'AUTO', '2026-11-17 17:35:00')");
            statement.execute("insert into biz_lesson_assignment_history"
                    + " (assignment_id, lesson_id, next_lesson_id, entry_year, class_code, dept_id,"
                    + "  assigner_id, assigned_time, advanced_by, advance_source, advanced_time)"
                    + " values (3, 990100, 990200, '2021', '5', 139, 104, null, 104, 'AUTO', '2026-11-17 17:35:00')");
        }
    }
}
