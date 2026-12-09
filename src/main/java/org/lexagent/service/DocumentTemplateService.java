package org.lexagent.service;

import org.lexagent.model.dto.DocumentTemplateAdminDTO;
import org.lexagent.model.entity.DocumentTemplate;
import org.lexagent.model.vo.DocumentSampleExportVO;
import org.lexagent.model.vo.DocumentTemplateAdminVO;
import org.lexagent.model.vo.DocumentTemplateStatsVO;

import java.util.List;

/**
 * 文书模板服务（V3.0）
 * 模板章节结构与字段校验规则由服务端控制，不由模型临时生成
 */
public interface DocumentTemplateService {

    /**
     * 按文书类型获取最新启用的模板
     *
     * @param documentType 文书类型编码
     * @return 模板实体，未找到返回 null
     */
    DocumentTemplate getEnabledByType(String documentType);

    // ==================== 管理端（V3.0 管理员自定义模板） ====================

    /**
     * 管理端列表：模板 + 类型字典联查（每个类型一行，含最新模板详情）
     */
    List<DocumentTemplateAdminVO> adminList();

    /**
     * 新增/更新模板（类型字典 + 模板一体保存）：
     * - 类型不存在时创建字典；存在时更新名称/关键词/描述
     * - 模板新增时 template_version=1；更新时版本 +1（历史版本保留，enabled 置 0）
     * - 保存前做 JSON 结构校验（校验失败抛 BusinessException，不入库）
     *
     * @param dto      模板数据
     * @param isNewType 类型编码是否允许新建（true=新增模式，false=更新模式）
     * @return 保存后的模板VO
     */
    DocumentTemplateAdminVO saveTemplate(DocumentTemplateAdminDTO dto, boolean isNewType);

    /**
     * 停用类型及其模板（已有文书仍可编辑/导出，只是不能再新增生成）
     */
    void disableTemplate(String documentType);

    /**
     * 模板使用统计：按类型聚合文书数量/近30天增量/确认占比/审核通过率/最近生成时间
     */
    List<DocumentTemplateStatsVO> usageStats();

    /**
     * 按模板结构生成样例文书文件（骨架 + 占位符，不含任何编造信息），
     * 复用真实的 DOCX/PDF 导出渲染器——管理员配置模板后可即时验证导出效果。
     * 样例文件不落 document_exports 记录，读取后即删。
     *
     * @param typeCode   文书类型编码（须有启用模板）
     * @param exportType DOCX / PDF
     * @return 文件名与文件内容
     */
    DocumentSampleExportVO exportSample(String typeCode, String exportType);
}
