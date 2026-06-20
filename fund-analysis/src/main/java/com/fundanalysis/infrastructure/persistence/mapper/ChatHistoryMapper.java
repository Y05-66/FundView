package com.fundanalysis.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundanalysis.infrastructure.persistence.entity.ChatHistoryEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 聊天历史 Mapper 接口
 * <p>提供对 chat_history 表的 CRUD 操作，继承 MyBatis-Plus 的 BaseMapper</p>
 */
@Mapper
public interface ChatHistoryMapper extends BaseMapper<ChatHistoryEntity> {
}
