package org.lexagent.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.lexagent.model.entity.DocumentExport;

/**
 * 文书导出记录 Mapper
 */
@Mapper
public interface DocumentExportMapper extends BaseMapper<DocumentExport> {
}
