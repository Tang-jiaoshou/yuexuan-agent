package com.yuexuan.agent.rag;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 关键词召回（稀疏检索）
 *
 * 为什么需要它：向量检索擅长语义，"退货"和"退款"能对上，
 * 但面对条款编号、金额、专有名词时经常漏，所以补一路关键词召回。
 *
 * 说明：这里是简化实现（PostgreSQL ILIKE + Java 打分），
 * 生产环境一般用 Elasticsearch 的 BM25，或者 PostgreSQL 的 pg_jieba + tsvector。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KeywordSearcher {

    @Qualifier("vectorJdbcTemplate")
    private final JdbcTemplate jdbcTemplate;

    private final ObjectMapper objectMapper;

    @Value("${app.vector.table-name:policy_vectors}")
    private String tableName;

    /** 中文切 2 字片段时要去掉的噪音词 */
    private static final Set<String> STOP = Set.of("什么", "怎么", "可以", "这个", "那个",
            "请问", "一下", "我的", "你们", "是否", "如果", "就是", "还是");

    public List<Document> search(String question, int topK) {
        List<String> terms = extractTerms(question);
        if (terms.isEmpty()) {
            return List.of();
        }
        // 用 OR 把候选捞出来，打分在 Java 里做（数据量小的时候完全够）
        StringBuilder sql = new StringBuilder(
                "SELECT id, content, metadata::text AS meta FROM " + tableName + " WHERE ");
        for (int i = 0; i < terms.size(); i++) {
            sql.append(i == 0 ? "" : " OR ").append("content ILIKE ?");
        }
        sql.append(" LIMIT 200");

        Object[] args = terms.stream().map(t -> "%" + t + "%").toArray();

        List<Map<String, Object>> rows;
        try {
            rows = jdbcTemplate.queryForList(sql.toString(), args);
        } catch (Exception e) {
            // 关键词召回失败不能影响主流程，降级为只有向量召回
            log.warn("[Keyword] 召回失败，降级: {}", e.getMessage());
            return List.of();
        }

        List<Document> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String content = String.valueOf(row.get("content"));
            long hit = terms.stream().filter(content::contains).count();
            if (hit == 0) {
                continue;
            }
            Map<String, Object> metadata = parseMeta(String.valueOf(row.get("meta")));
            metadata.put("keywordHits", hit);
            result.add(new Document(String.valueOf(row.get("id")), content, metadata));
        }
        result.sort(Comparator.comparingInt(
                d -> -((Number) d.getMetadata().getOrDefault("keywordHits", 0)).intValue()));
        return result.size() > topK ? result.subList(0, topK) : result;
    }

    /**
     * 中文没有空格，简单按 2 字滑窗切，去掉噪音词
     * 例："退货运费谁出" -> [退货, 货运, 运费, 费谁, 谁出]
     */
    private List<String> extractTerms(String question) {
        String q = question.replaceAll("[\\p{Punct}\\s]", "");
        Set<String> terms = new LinkedHashSet<>();
        for (int i = 0; i + 2 <= q.length(); i++) {
            String t = q.substring(i, i + 2);
            if (!STOP.contains(t) && !t.matches(".*[0-9].*")) {
                terms.add(t);
            }
        }
        return new ArrayList<>(terms);
    }

    private Map<String, Object> parseMeta(String json) {
        try {
            if (json == null || json.isBlank() || "null".equals(json)) {
                return new HashMap<>();
            }
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            return new HashMap<>();
        }
    }
}
