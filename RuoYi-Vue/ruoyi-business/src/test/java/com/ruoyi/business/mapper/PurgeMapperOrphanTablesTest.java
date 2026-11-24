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
import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 用真实 MyBatis XML 与 SQLite 固定课程清除时六张"只有子键、没有 lesson_id"的表也被清掉。
 * <p>
 * 这六张表此前不在删除链路里：AI 事件/采用审计按 job_id 关联，分组快照的组/成员按 snapshot_id 关联，
 * 理论/打字重做历史虽有 lesson_id 却从未被任何语句删除。课程删掉后它们就成了学生删除守卫永远数到的孤儿。
 */
class PurgeMapperOrphanTablesTest
{
    private Path databaseFile;
    private SqlSessionFactory sqlSessionFactory;

    @BeforeEach
    void setUp() throws Exception
    {
        databaseFile = Files.createTempFile("purge-orphan-tables-", ".db");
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
    void deletingLessonRemovesAiEventsAndAuditsBeforeJobs() throws Exception
    {
        try (SqlSession session = sqlSessionFactory.openSession())
        {
            PurgeMapper mapper = session.getMapper(PurgeMapper.class);
            // 顺序必须与 BizLessonServiceImpl 一致：先删事件/审计，再删任务，否则子键就找不到了。
            assertEquals(2, mapper.deleteAiEventsByLessons(Collections.singletonList(990100L)));
            assertEquals(1, mapper.deleteAiApplyAuditsByLessons(Collections.singletonList(990100L)));
            assertEquals(2, mapper.deleteAiJobsByLessons(Collections.singletonList(990100L)));
            session.commit();
        }

        assertCounts("biz_practical_ai_event", 1, "job_id", 3L);
        assertCounts("biz_practical_ai_apply_audit", 1, "job_id", 3L);
    }

    @Test
    void deletingLessonRemovesGroupSnapshotChildrenBeforeParent() throws Exception
    {
        try (SqlSession session = sqlSessionFactory.openSession())
        {
            PurgeMapper mapper = session.getMapper(PurgeMapper.class);
            assertEquals(3, mapper.deleteGroupSnapshotMembersByLessons(Collections.singletonList(990100L)));
            assertEquals(2, mapper.deleteGroupSnapshotGroupsByLessons(Collections.singletonList(990100L)));
            assertEquals(1, mapper.deleteGroupSnapshotsByLessons(Collections.singletonList(990100L)));
            session.commit();
        }

        // 另一门课的快照及其子表完整保留。
        assertCounts("biz_lesson_group_snapshot", 1, "lesson_id", 990200L);
        assertCounts("biz_lesson_group_snapshot_group", 1, "snapshot_group_id", 3L);
        assertCounts("biz_lesson_group_snapshot_member", 1, "student_id", 30L);
    }

    @Test
    void deletingLessonRemovesBothRedoHistories() throws Exception
    {
        try (SqlSession session = sqlSessionFactory.openSession())
        {
            PurgeMapper mapper = session.getMapper(PurgeMapper.class);
            assertEquals(2, mapper.deleteTheoryRedoHistoryByLessons(Arrays.asList(990100L, 990200L)));
            assertEquals(1, mapper.deleteTypingRedoHistoryByLessons(Arrays.asList(990100L, 990200L)));
            session.commit();
        }

        assertCounts("biz_theory_redo_history", 1, "lesson_id", 990300L);
        assertCounts("biz_typing_redo_history", 0, "lesson_id", 990300L);
    }

    @Test
    void deletingUnrelatedLessonLeavesOrphanTablesUntouched() throws Exception
    {
        try (SqlSession session = sqlSessionFactory.openSession())
        {
            PurgeMapper mapper = session.getMapper(PurgeMapper.class);
            assertEquals(0, mapper.deleteAiEventsByLessons(Collections.singletonList(990999L)));
            assertEquals(0, mapper.deleteAiApplyAuditsByLessons(Collections.singletonList(990999L)));
            assertEquals(0, mapper.deleteGroupSnapshotMembersByLessons(Collections.singletonList(990999L)));
            assertEquals(0, mapper.deleteGroupSnapshotGroupsByLessons(Collections.singletonList(990999L)));
            assertEquals(0, mapper.deleteTheoryRedoHistoryByLessons(Collections.singletonList(990999L)));
            assertEquals(0, mapper.deleteTypingRedoHistoryByLessons(Collections.singletonList(990999L)));
            session.commit();
        }

        assertTotal("biz_practical_ai_event", 3);
        assertTotal("biz_lesson_group_snapshot_member", 4);
        assertTotal("biz_theory_redo_history", 3);
        assertTotal("biz_typing_redo_history", 1);
    }

    private void assertCounts(String table, long expected, String column, long id) throws Exception
    {
        try (Connection connection = sqlSessionFactory.openSession().getConnection();
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("select count(*) from " + table
                     + " where " + column + " = " + id))
        {
            rows.next();
            assertEquals(expected, rows.getLong(1), table + " by " + column + "=" + id);
        }
    }

    private void assertTotal(String table, long expected) throws Exception
    {
        try (Connection connection = sqlSessionFactory.openSession().getConnection();
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("select count(*) from " + table))
        {
            rows.next();
            assertEquals(expected, rows.getLong(1), table + " total");
        }
    }

    private void createSchema(DataSource dataSource) throws Exception
    {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement())
        {
            statement.execute("create table biz_practical_ai_job (job_id integer primary key, lesson_id integer not null)");
            statement.execute("create table biz_practical_ai_event (event_id integer primary key, job_id integer not null, event_message text)");
            statement.execute("create table biz_practical_ai_apply_audit (audit_id integer primary key, job_id integer not null, answer_id integer)");
            statement.execute("create table biz_lesson_group_snapshot (snapshot_id integer primary key, lesson_id integer not null)");
            statement.execute("create table biz_lesson_group_snapshot_group (snapshot_group_id integer primary key, snapshot_id integer not null, group_name text)");
            statement.execute("create table biz_lesson_group_snapshot_member (snapshot_id integer not null, snapshot_group_id integer not null, student_id integer not null)");
            statement.execute("create table biz_theory_redo_history (redo_id integer primary key, lesson_id integer not null, student_id integer not null)");
            statement.execute("create table biz_typing_redo_history (redo_id integer primary key, lesson_id integer not null, student_id integer not null)");

            // 课 990100 有两个 AI 任务（各带事件与审计），课 990200 有一个任务，保持不动。
            statement.execute("insert into biz_practical_ai_job values (1, 990100)");
            statement.execute("insert into biz_practical_ai_job values (2, 990100)");
            statement.execute("insert into biz_practical_ai_job values (3, 990200)");
            statement.execute("insert into biz_practical_ai_event values (1, 1, 'created')");
            statement.execute("insert into biz_practical_ai_event values (2, 2, 'finished')");
            statement.execute("insert into biz_practical_ai_event values (3, 3, 'created')");
            statement.execute("insert into biz_practical_ai_apply_audit values (1, 1, 501)");
            statement.execute("insert into biz_practical_ai_apply_audit values (2, 3, 502)");

            // 课 990100 一个快照两组三成员；课 990200 一个快照一组一成员。
            statement.execute("insert into biz_lesson_group_snapshot values (1, 990100)");
            statement.execute("insert into biz_lesson_group_snapshot values (2, 990200)");
            statement.execute("insert into biz_lesson_group_snapshot_group values (1, 1, 'A')");
            statement.execute("insert into biz_lesson_group_snapshot_group values (2, 1, 'B')");
            statement.execute("insert into biz_lesson_group_snapshot_group values (3, 2, 'C')");
            statement.execute("insert into biz_lesson_group_snapshot_member values (1, 1, 10)");
            statement.execute("insert into biz_lesson_group_snapshot_member values (1, 1, 11)");
            statement.execute("insert into biz_lesson_group_snapshot_member values (1, 2, 12)");
            statement.execute("insert into biz_lesson_group_snapshot_member values (2, 3, 30)");

            statement.execute("insert into biz_theory_redo_history values (1, 990100, 10)");
            statement.execute("insert into biz_theory_redo_history values (2, 990200, 11)");
            statement.execute("insert into biz_theory_redo_history values (3, 990300, 12)");
            statement.execute("insert into biz_typing_redo_history values (1, 990100, 10)");
        }
    }
}
