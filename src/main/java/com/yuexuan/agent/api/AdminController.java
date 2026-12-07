package com.yuexuan.agent.api;

import com.yuexuan.agent.common.R;
import com.yuexuan.agent.domain.AuditTask;
import com.yuexuan.agent.refund.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * B 端坐席工作台接口
 */
@RestController
@RequestMapping("/api/admin/audit")
@RequiredArgsConstructor
public class AdminController {

    private final AuditService auditService;

    /** 待审队列 */
    @GetMapping("/pending")
    public R<List<AuditTask>> pending() {
        return R.ok(auditService.pendingList());
    }

    /** 审批：approve=true 通过，false 驳回 */
    @PostMapping("/{taskId}/decide")
    public R<Void> decide(@PathVariable Long taskId,
                          @RequestParam boolean approve,
                          @RequestParam(required = false, defaultValue = "") String remark,
                          @RequestHeader(value = "X-Admin", defaultValue = "seat01") String operator) {
        auditService.decide(taskId, approve, remark, operator);
        return R.ok(null);
    }
}
