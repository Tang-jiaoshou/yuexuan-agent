package com.yuexuan.agent.config;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * 向量库配置（PostgreSQL + pgvector）
 *
 * 为什么单独建数据源：MySQL 存业务数据，PostgreSQL 存向量，两边不能混。
 * 生产环境应该用连接池（Hikari），这里为了让你看清楚，用最直白的 DriverManagerDataSource。
 */
@Configuration
public class VectorStoreConfig {

    @Value("${app.vector.datasource.url}")
    private String url;

    @Value("${app.vector.datasource.username}")
    private String username;

    @Value("${app.vector.datasource.password}")
    private String password;

    @Value("${app.vector.datasource.driver-class-name}")
    private String driverClassName;

    @Value("${app.vector.dimensions}")
    private int dimensions;

    @Value("${app.vector.table-name}")
    private String tableName;

    @Bean("vectorJdbcTemplate")
    public JdbcTemplate vectorJdbcTemplate() {
        DriverManagerDataSource ds = new DriverManagerDataSource();
        ds.setUrl(url);
        ds.setUsername(username);
        ds.setPassword(password);
        ds.setDriverClassName(driverClassName);
        return new JdbcTemplate(ds);
    }

    /**
     * PgVectorStore
     * initializeSchema(true)：第一次启动自动建表和向量索引（生产建议关掉，用 SQL 脚本管控）
     */
    @Bean
    public VectorStore vectorStore(@Qualifier("vectorJdbcTemplate") JdbcTemplate jdbcTemplate,
                                   EmbeddingModel embeddingModel) {
        return PgVectorStore.builder(jdbcTemplate, embeddingModel)
                .dimensions(dimensions)
                .vectorTableName(tableName)
                .initializeSchema(true)
                .build();
    }
}
