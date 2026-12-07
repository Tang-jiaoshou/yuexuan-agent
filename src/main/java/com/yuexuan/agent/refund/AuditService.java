package com.yuexuan.agent.refund;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yuexuan.agent.common.BizException;
import com.yuexuan.agent.domain.AuditTask;
import com.yuexuan.agent.domain.RefundApply;
import com.yuexuan.agent.mapper.AuditTaskMapper;
import com.yuexuan.agent.mapper.RefundApplyMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 坐席审核服务（B 端工作台用的）
 *
 * HITL（Human In The Loop）：高风险决策由人来做，系统只负责排队和留痕。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditTaskMapper auditTaskMapper;
    private final RefundApplyMapper refundApplyMapper;

    /** 待审队列，按提交时间正序（先到先审，避免大额单被饿死） */
    public List<AuditTask> pendingList() {
        return auditTaskMapper.selectList(new LambdaQueryWrapper<AuditTask>()
                .eq(AuditTask::getStatus, "PENDING")
                .orderByAsc(AuditTask::getCreatedAt));
    }

    /**
     * 审批决策
     */
    @Transactional(rollbackFor = Exception.class)
    public void decide(Long taskId, boolean approve, String remark, String operator) {
        AuditTask task = auditTaskMapper.selectById(taskId);
        if (task == null) {
            throw new BizException(404, "审核任务不存在");
        }
        if (!"PENDING".equals(task.getStatus())) {
            throw new BizException("该任务已处理，请勿重复审批");
        }

        task.setStatus(approve ? "APPROVED" : "REJECTED");
        task.setRemark(remark);
        task.setDecidedAt(LocalDateTime.now());
        auditTaskMapper.updateById(task);

        RefundApply apply = refundApplyMapper.selectById(task.getRefundId());
        if (apply != null) {
            apply.setStatus(approve ? "APPROVED" : "REJECTED");
            apply.setReviewedBy(operator);
            apply.setReviewedAt(LocalDateTime.now());
            refundApplyMapper.updateById(apply);
        }
        log.info("[Audit] taskId={} 决策={} 操作人={}", taskId, task.getStatus(), operator);
    }
}
