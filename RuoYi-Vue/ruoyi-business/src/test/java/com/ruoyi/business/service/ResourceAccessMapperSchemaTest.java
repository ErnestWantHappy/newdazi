package com.ruoyi.business.service;

import com.ruoyi.business.mapper.ResourceAccessMapper;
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
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * 用真实 MyBatis XML 与 SQLite 验证资源归属查询只依赖真实存在的列。
 * <p>
 * 生产库的 biz_question 没有 dept_id；历史上该查询多选了一列 dept_id，
 * 使所有没有业务归属的通用资源（教研图片、头像）在鉴权时抛 Unknown column，
 * 最终被 Controller 统一转成 404。这里用“不带 dept_id 的题目表”固定住该回归。
 */
class ResourceAccessMapperSchemaTest
{
    private Path databaseFile;
    private SqlSessionFactory sqlSessionFactory;

    @BeforeEach
    void setUp() throws Exception
    {
        databaseFile = Files.createTempFile("resource-access-", ".db");
        DataSource dataSource = new UnpooledDataSource("org.sqlite.JDBC",
                "jdbc:sqlite:" + databaseFile.toAbsolutePath(), null, null);
        createSchemaAndSeed(dataSource);

        Configuration configuration = new Configuration(new Environment(
                "test", new JdbcTransactionFactory(), dataSource));
        String resource = "mapper/business/ResourceAccessMapper.xml";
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
    void questionOwnerQueryWorksWithoutQuestionDeptIdColumn() throws Exception
    {
        try (SqlSession session = sqlSessionFactory.openSession())
        {
            ResourceAccessMapper mapper = session.getMapper(ResourceAccessMapper.class);
            Map<String, Object> owner = mapper.selectQuestionOwnerByResource(
                    "/profile/upload/2026/11/17/student-material.docx");

            assertEquals(991954L, ((Number) owner.get("questionId")).longValue());
            assertEquals(554L, ((Number) owner.get("creatorId")).longValue());
            // 不再返回不存在的 deptId，调用方本来也没有使用它。
            assertFalse(owner.containsKey("deptId"));
        }
    }

    private void createSchemaAndSeed(DataSource dataSource) throws Exception
    {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement())
        {
            // 刻意不建 dept_id，与生产 biz_question 保持一致。
            statement.execute("create table biz_question ("
                    + "question_id integer primary key, creator_id integer, file_path text, preview_path text)");
            statement.execute("create table biz_practical_question_material ("
                    + "material_id integer primary key autoincrement, question_id integer,"
                    + "resource_path text, material_type text)");
            statement.execute("insert into biz_question (question_id, creator_id) values (991954, 554)");
            statement.execute("insert into biz_practical_question_material"
                    + " (question_id, resource_path, material_type)"
                    + " values (991954, '/profile/upload/2026/11/17/student-material.docx', 'STARTER')");
        }
    }
}
