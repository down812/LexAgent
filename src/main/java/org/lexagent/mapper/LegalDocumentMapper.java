package org.lexagent.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.lexagent.model.entity.LegalDocument;

/**
 * 法律文书 Mapper
 */
@Mapper
public interface LegalDocumentMapper extends BaseMapper<LegalDocument> {
}
