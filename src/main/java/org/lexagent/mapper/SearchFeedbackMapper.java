package org.lexagent.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.lexagent.model.entity.SearchFeedback;

/**
 * 检索相关性评价 Mapper
 */
@Mapper
public interface SearchFeedbackMapper extends BaseMapper<SearchFeedback> {
}
