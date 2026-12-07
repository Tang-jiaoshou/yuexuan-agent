package com.yuexuan.agent.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yuexuan.agent.domain.Order;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface OrderMapper extends BaseMapper<Order> {
}
