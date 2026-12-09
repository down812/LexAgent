package org.lexagent.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.lexagent.model.entity.DocumentType;

/**
 * 文书类型字典 Mapper
 */
@Mapper
public interface DocumentTypeMapper extends BaseMapper<DocumentType> {
}
