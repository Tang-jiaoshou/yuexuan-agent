package com.yuexuan.agent.api;

import com.yuexuan.agent.common.R;
import com.yuexuan.agent.rag.KnowledgeIngestService;
import com.yuexuan.agent.rag.PolicyQaService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 知识库管理接口
 */
@RestController
@RequestMapping("/api/knowledge")
@RequiredArgsConstructor
public class KnowledgeController {

    private final KnowledgeIngestService ingestService;
    private final PolicyQaService policyQaService;

    /** 一键导入 classpath:data/policy 下的政策文档 */
    @PostMapping("/ingest")
    public R<Map<String, Integer>> ingest() {
        int count = ingestService.ingestAll();
        return R.ok(Map.of("chunks", count));
    }

    /** 检索调试：直接看召回结果和融合排序，调 RAG 时最常用的接口 */
    @GetMapping("/search")
    public R<Map<String, Object>> search(@RequestParam String q) {
        PolicyQaService.RagResult result = policyQaService.retrieve(q);
        return R.ok(Map.of(
                "hit", result.hit(),
                "topScore", result.topScore(),
                "citations", result.citations()
        ));
    }
}
