package com.ruoyi.business.service;

import com.ruoyi.business.domain.BizLessonQuestion;
import com.ruoyi.business.domain.vo.StudentLessonQuestionVo;
import com.ruoyi.business.mapper.BizLessonQuestionMapper;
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
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 使用真实 MyBatis XML 与 SQLite 验证课程覆盖列：同一道共享题在不同课程得到不同有效时长，
 * 题库原值不变，学生取题拿到本课程时长。
 */
class LessonTypingDurationOverrideMapperTest
{
    private Path databaseFile;
    private DataSource dataSource;
    private SqlSessionFactory sqlSessionFactory;

    @BeforeEach
    void setUp() throws Exception
    {
        databaseFile = Files.createTempFile("lesson-typing-duration-", ".db");
        dataSource = new UnpooledDataSource("org.sqlite.JDBC",
                "jdbc:sqlite:" + databaseFile.toAbsolutePath(), null, null);
        createSchemaAndSeed();

        Configuration configuration = new Configuration(new Environment(
                "test", new JdbcTransactionFactory(), dataSource));
        configuration.getTypeAliasRegistry().registerAlias("BizLessonQuestion", BizLessonQuestion.class);
        String resource = "mapper/business/BizLessonQuestionMapper.xml";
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
    void eachCourseUsesItsOwnDurationAndQuestionStaysUnchanged() throws Exception
    {
        try (SqlSession session = sqlSessionFactory.openSession())
        {
            BizLessonQuestionMapper mapper = session.getMapper(BizLessonQuestionMapper.class);

            assertEquals(Integer.valueOf(12), mapper.selectDetailsByLessonId(100L).get(0).getTypingDuration());
            assertEquals(Integer.valueOf(8), mapper.selectDetailsByLessonId(200L).get(0).getTypingDuration());
            assertEquals(Integer.valueOf(5), mapper.selectDetailsByLessonId(300L).get(0).getTypingDuration());
            assertEquals(Integer.valueOf(12), mapper.selectByLessonId(100L).get(0).getTypingDurationOverride());

            List<StudentLessonQuestionVo> studentQuestions = new GuideSheetStudentViewService()
                    .toStudentLessonQuestions(mapper.selectDetailsByLessonId(100L));
            assertEquals(Integer.valueOf(12), studentQuestions.get(0).getTypingDuration());
        }
        assertEquals(Integer.valueOf(5), originalQuestionDuration());
    }

    @Test
    void batchInsertPersistsPerCourseOverrideForTheSameSharedQuestion() throws Exception
    {
        try (SqlSession session = sqlSessionFactory.openSession(true))
        {
            BizLessonQuestionMapper mapper = session.getMapper(BizLessonQuestionMapper.class);
            mapper.batchInsert(Arrays.asList(
                    relation(400L, 15),
                    relation(500L, 20),
                    relation(600L, null)));
        }
        try (SqlSession session = sqlSessionFactory.openSession())
        {
            BizLessonQuestionMapper mapper = session.getMapper(BizLessonQuestionMapper.class);
            assertEquals(Integer.valueOf(15), mapper.selectDetailsByLessonId(400L).get(0).getTypingDuration());
            assertEquals(Integer.valueOf(20), mapper.selectDetailsByLessonId(500L).get(0).getTypingDuration());
            // 空覆盖值按 INTEGER 绑定，回落到题库时长。
            assertEquals(Integer.valueOf(5), mapper.selectDetailsByLessonId(600L).get(0).getTypingDuration());
            // 新建关联不会顺带修改已有课程的覆盖和题库。
            assertEquals(Integer.valueOf(12), mapper.selectDetailsByLessonId(100L).get(0).getTypingDuration());
        }
        assertEquals(Integer.valueOf(5), originalQuestionDuration());
    }

    private BizLessonQuestion relation(Long lessonId, Integer override)
    {
        BizLessonQuestion relation = new BizLessonQuestion();
        relation.setLessonId(lessonId);
        relation.setQuestionId(77L);
        relation.setQuestionScore(100L);
        relation.setOrderNum(1L);
        relation.setTypingDurationOverride(override);
        return relation;
    }

    private Integer originalQuestionDuration() throws Exception
    {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "select typing_duration from biz_question where question_id = 77"))
        {
            try (ResultSet resultSet = statement.executeQuery())
            {
                resultSet.next();
                return resultSet.getInt(1);
            }
        }
    }

    private void createSchemaAndSeed() throws Exception
    {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement())
        {
            statement.execute("create table biz_question ("
                    + "question_id integer primary key, media_json text, question_type text,"
                    + "question_content text, option_a text, option_b text, option_c text, option_d text,"
                    + "answer text, typing_duration integer, word_count integer, preview_path text,"
                    + "file_path text, practical_allowed_extensions text, practical_mode text,"
                    + "practical_image_max_count integer, creator_id integer, is_public text)");
            statement.execute("create table biz_lesson_question ("
                    + "id integer primary key autoincrement, lesson_id integer not null,"
                    + "question_id integer not null, question_score integer, order_num integer,"
                    + "typing_duration_override integer)");
            statement.execute("create table biz_scoring_item ("
                    + "item_id integer primary key autoincrement, question_id integer,"
                    + "item_name text, item_score integer, order_num integer)");
            statement.execute("insert into biz_question (question_id, question_type, question_content,"
                    + "typing_duration, creator_id, is_public) values (77, 'typing', '共享原文', 5, 99, 'N')");
            statement.execute("insert into biz_lesson_question"
                    + " (lesson_id, question_id, question_score, order_num, typing_duration_override)"
                    + " values (100, 77, 100, 1, 12), (200, 77, 100, 1, 8), (300, 77, 100, 1, null)");
        }
    }
}
