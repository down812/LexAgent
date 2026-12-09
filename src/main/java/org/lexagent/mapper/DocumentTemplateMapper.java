package org.lexagent.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.lexagent.model.entity.DocumentTemplate;

/**
 * 文书模板 Mapper
 */
@Mapper
public interface DocumentTemplateMapper extends BaseMapper<DocumentTemplate> {
}
