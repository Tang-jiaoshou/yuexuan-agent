package com.yuexuan.agent.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yuexuan.agent.domain.ChatSession;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ChatSessionMapper extends BaseMapper<ChatSession> {
}
