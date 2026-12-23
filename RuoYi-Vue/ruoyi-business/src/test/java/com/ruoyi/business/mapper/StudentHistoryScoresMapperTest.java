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
import java.sql.Statement;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 用真实 MyBatis XML 与 SQLite 固定学生历史成绩单的分子分母口径。
 * <p>
 * 此前得分只累计学生有答案行的题，满分却累计课程全部题：学生漏做一道题，
 * 分母就比各分项满分之和多出一截（如 68/120 而分项相加只有 68/80）。
 */
class StudentHistoryScoresMapperTest
{
    private Path databaseFile;
    private SqlSessionFactory sqlSessionFactory;

    @BeforeEach
    void setUp() throws Exception
    {
        databaseFile = Files.createTempFile("student-history-scores-", ".db");
        DataSource dataSource = withConcat(new UnpooledDataSource("org.sqlite.JDBC",
                "jdbc:sqlite:" + databaseFile.toAbsolutePath(), null, null));
        createSchema(dataSource);

        Configuration configuration = new Configuration(new Environment(
                "test", new JdbcTransactionFactory(), dataSource));
        String resource = "mapper/business/BizStudentAnswerMapper.xml";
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
    void skippedQuestionCountsZeroInEveryDenominatorInsteadOfOnlyTheTotal() throws Exception
    {
        // 课程 100 分 = 打字 40 + 理论 20 + 操作 40；学生甲只做打字得 30，漏做理论题和操作题。
        seedLesson(990100L, "网络资源", new String[][]{
                {"typing", null, "40"}, {"choice", null, "20"}, {"practical", "FILE", "40"}});
        seedAnswer(1L, 990100L, questionId(990100L, 1), "30", "2026-11-20 10:00:00");
        // 学生乙同课全做：总分与分项分母应与甲完全一致。
        seedAnswer(2L, 990100L, questionId(990100L, 1), "40", "2026-11-20 11:00:00");
        seedAnswer(2L, 990100L, questionId(990100L, 2), "20", "2026-11-20 11:00:00");
        seedAnswer(2L, 990100L, questionId(990100L, 3), "40", "2026-11-20 11:00:00");

        Map<String, Object> skipped = historyOf(1L).get(0);
        assertEquals(100L, number(skipped.get("totalScore")));
        assertEquals(30L, number(skipped.get("myScore")));
        assertEquals("30/40", skipped.get("typingScore"));
        assertEquals("0/20", skipped.get("theoryScore"));
        assertEquals("0/40", skipped.get("practicalScore"));
        assertEquals("0/40", skipped.get("filePracticalScore"));
        assertEquals("0/0", skipped.get("pythonPracticalScore"));
        assertEquals("0/0", skipped.get("flowchartPracticalScore"));

        Map<String, Object> complete = historyOf(2L).get(0);
        assertEquals(100L, number(complete.get("totalScore")));
        assertEquals(100L, number(complete.get("myScore")));
        assertEquals("40/40", complete.get("typingScore"));
        assertEquals("20/20", complete.get("theoryScore"));
        assertEquals("40/40", complete.get("practicalScore"));
    }

    @Test
    void practicalModesAreSplitFromLessonTotalsNotFromAnsweredRows() throws Exception
    {
        // 操作题同时含文件/Python/画程三种模式，学生只交了画程；文件与 Python 的满分也要出现在分项里。
        seedLesson(990200L, "DHCP", new String[][]{
                {"typing", null, "15"}, {"practical", "FILE", "30"},
                {"practical", "PYTHON", "20"}, {"practical", "FLOWCHART", "35"}});
        seedAnswer(3L, 990200L, questionId(990200L, 1), "10", "2026-11-03 09:00:00");
        seedAnswer(3L, 990200L, questionId(990200L, 4), "35", "2026-11-03 09:05:00");

        Map<String, Object> row = historyOf(3L).get(0);
        assertEquals(100L, number(row.get("totalScore")));
        assertEquals(45L, number(row.get("myScore")));
        assertEquals("10/15", row.get("typingScore"));
        assertEquals("0/0", row.get("theoryScore"));
        assertEquals("35/85", row.get("practicalScore"));
        assertEquals("0/30", row.get("filePracticalScore"));
        assertEquals("0/20", row.get("pythonPracticalScore"));
        assertEquals("35/35", row.get("flowchartPracticalScore"));
    }

    @Test
    void lessonWithoutAnyAnswerIsNotListedAndOtherStudentIsIsolated() throws Exception
    {
        seedLesson(990300L, "TCP/IP", new String[][]{{"choice", null, "25"}});
        seedLesson(990400L, "接入", new String[][]{{"typing", null, "20"}});
        seedAnswer(4L, 990400L, questionId(990400L, 1), "18", "2026-11-22 13:00:00");

        // 学生 4 没在 990300 答过题，成绩单不出现该课；学生 5 一题未答，成绩单为空。
        List<Map<String, Object>> rows = historyOf(4L);
        assertEquals(1, rows.size());
        assertEquals(990400L, number(rows.get(0).get("lessonId")));
        assertEquals("18/20", rows.get(0).get("typingScore"));
        assertEquals(0, historyOf(5L).size());
    }

    @Test
    void historicalBindingKeepsOldQuestionWhenTemplateWasReplaced() throws Exception
    {
        seedLesson(990500L, "云存储", new String[][]{
                {"practical", "FILE", "50"}, {"practical", "FILE", "100"}});
        seedAnswer(6L, 990500L, questionId(990500L, 1), "40", "2026-12-23 08:40:00");
        try (Connection connection = sqlSessionFactory.getConfiguration().getEnvironment().getDataSource().getConnection();
             Statement statement = connection.createStatement())
        {
            statement.executeUpdate("INSERT INTO biz_lesson_class_question"
                    + "(lesson_id, dept_id, entry_year, class_code, question_id, question_score, order_num) VALUES "
                    + "(990500, 9, '2026', '1', " + questionId(990500L, 1) + ", 50, 1)");
        }

        Map<String, Object> row = historyOf(6L).get(0);
        assertEquals(50L, number(row.get("totalScore")));
        assertEquals(40L, number(row.get("myScore")));
        assertEquals("40/50", row.get("practicalScore"));
    }

    private List<Map<String, Object>> historyOf(Long studentId)
    {
        try (SqlSession session = sqlSessionFactory.openSession())
        {
            BizStudentAnswerMapper mapper = session.getMapper(BizStudentAnswerMapper.class);
            return mapper.selectHistoryScores(studentId,
                    java.sql.Timestamp.valueOf("2026-01-01 00:00:00"),
                    java.sql.Timestamp.valueOf("2027-01-01 00:00:00"));
        }
    }

    private long number(Object value)
    {
        return ((Number) value).longValue();
    }

    /** 与 seedLesson 的题号规则一致：课程 ID × 10 + 课内序号。 */
    private static long questionId(long lessonId, int order)
    {
        return lessonId * 10 + order;
    }

    private void seedLesson(long lessonId, String title, String[][] questions) throws Exception
    {
        try (Connection connection = sqlSessionFactory.getConfiguration().getEnvironment().getDataSource().getConnection();
             Statement statement = connection.createStatement())
        {
            statement.executeUpdate("INSERT INTO biz_lesson(lesson_id, lesson_title) VALUES (" + lessonId + ", '" + title + "')");
            int order = 1;
            for (String[] question : questions)
            {
                long questionId = questionId(lessonId, order);
                String mode = question[1] == null ? "NULL" : "'" + question[1] + "'";
                statement.executeUpdate("INSERT INTO biz_question(question_id, question_type, practical_mode) VALUES ("
                        + questionId + ", '" + question[0] + "', " + mode + ")");
                statement.executeUpdate("INSERT INTO biz_lesson_question(lesson_id, question_id, question_score, order_num) VALUES ("
                        + lessonId + ", " + questionId + ", " + question[2] + ", " + order + ")");
                order++;
            }
        }
    }

    private void seedAnswer(long studentId, long lessonId, long questionId, String score, String submitTime) throws Exception
    {
        try (Connection connection = sqlSessionFactory.getConfiguration().getEnvironment().getDataSource().getConnection();
             Statement statement = connection.createStatement())
        {
            // SQLite JDBC 把 Timestamp 参数绑定为毫秒整数，测试列也存毫秒，保证与 XML 里的范围比较同类型。
            long epochMillis = java.sql.Timestamp.valueOf(submitTime).getTime();
            statement.executeUpdate("INSERT INTO biz_student_answer(student_id, lesson_id, question_id, score, submit_time) VALUES ("
                    + studentId + ", " + lessonId + ", " + questionId + ", " + score + ", " + epochMillis + ")");
        }
    }

    private void createSchema(DataSource dataSource) throws Exception
    {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement())
        {
            statement.executeUpdate("CREATE TABLE sys_user(user_id INTEGER PRIMARY KEY, dept_id INTEGER)");
            statement.executeUpdate("CREATE TABLE biz_student(student_id INTEGER PRIMARY KEY, user_id INTEGER, entry_year VARCHAR(20), class_code VARCHAR(20))");
            statement.executeUpdate("CREATE TABLE biz_lesson(lesson_id INTEGER PRIMARY KEY, lesson_title VARCHAR(200))");
            statement.executeUpdate("CREATE TABLE biz_question(question_id INTEGER PRIMARY KEY, question_type VARCHAR(20), practical_mode VARCHAR(20))");
            statement.executeUpdate("CREATE TABLE biz_lesson_question(lesson_id INTEGER, question_id INTEGER, question_score INTEGER, order_num INTEGER)");
            statement.executeUpdate("CREATE TABLE biz_lesson_class_question(lesson_id INTEGER, dept_id INTEGER, entry_year VARCHAR(20), class_code VARCHAR(20), question_id INTEGER, question_score INTEGER, order_num INTEGER)");
            statement.executeUpdate("CREATE TABLE biz_student_answer(student_id INTEGER, lesson_id INTEGER, question_id INTEGER, score INTEGER, submit_time INTEGER)");
            for (int studentId = 1; studentId <= 6; studentId++)
            {
                statement.executeUpdate("INSERT INTO sys_user(user_id, dept_id) VALUES (" + studentId + ", 9)");
                statement.executeUpdate("INSERT INTO biz_student(student_id, user_id, entry_year, class_code) VALUES ("
                        + studentId + ", " + studentId + ", '2026', '1')");
            }
        }
    }

    /** SQLite 没有 CONCAT；UnpooledDataSource 每次开新连接，所以必须逐连接注册，保证 XML 原样执行。 */
    private static DataSource withConcat(DataSource delegate)
    {
        return new javax.sql.DataSource()
        {
            @Override
            public Connection getConnection() throws java.sql.SQLException
            {
                return registerConcat(delegate.getConnection());
            }

            @Override
            public Connection getConnection(String username, String password) throws java.sql.SQLException
            {
                return registerConcat(delegate.getConnection(username, password));
            }

            private Connection registerConcat(Connection connection) throws java.sql.SQLException
            {
                org.sqlite.Function.create(connection, "CONCAT", new org.sqlite.Function()
                {
                    @Override
                    public void xFunc() throws java.sql.SQLException
                    {
                        StringBuilder builder = new StringBuilder();
                        for (int index = 0; index < args(); index++)
                        {
                            String value = value_text(index);
                            if (value != null) builder.append(value);
                        }
                        result(builder.toString());
                    }
                });
                return connection;
            }

            @Override public java.io.PrintWriter getLogWriter() throws java.sql.SQLException { return delegate.getLogWriter(); }
            @Override public void setLogWriter(java.io.PrintWriter out) throws java.sql.SQLException { delegate.setLogWriter(out); }
            @Override public void setLoginTimeout(int seconds) throws java.sql.SQLException { delegate.setLoginTimeout(seconds); }
            @Override public int getLoginTimeout() throws java.sql.SQLException { return delegate.getLoginTimeout(); }
            @Override public java.util.logging.Logger getParentLogger() throws java.sql.SQLFeatureNotSupportedException { return delegate.getParentLogger(); }
            @Override public <T> T unwrap(Class<T> iface) throws java.sql.SQLException { return delegate.unwrap(iface); }
            @Override public boolean isWrapperFor(Class<?> iface) throws java.sql.SQLException { return delegate.isWrapperFor(iface); }
        };
    }
}
