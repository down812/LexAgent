package org.lexagent.service;

import org.lexagent.model.dto.DocumentQueryDTO;
import org.lexagent.model.dto.DocumentSaveDTO;
import org.lexagent.model.vo.DocumentTemplateVO;
import org.lexagent.model.vo.DocumentVO;
import org.lexagent.result.PageResult;

import java.util.List;

/**
 * 法律文书服务（V3.0）
 * <p>
 * 文书查询/编辑/归档/确认的持久化层，全部接口做属主校验（数据隔离）：
 * 仅文书属主与超级管理员可访问，未授权访问抛出异常（验收 21.5.8）。
 */
public interface DocumentService {

    /**
     * 分页查询当前用户的文书（含归档，可按类型/状态/案件筛选）
     */
    PageResult<DocumentVO> page(Integer pageNum, Integer pageSize, DocumentQueryDTO queryDTO);

    /**
     * 文书详情（含 content_json，供编辑器回显）
     */
    DocumentVO detail(Long id);

    /**
     * 保存文书内容（自动保存与手动保存共用）
     * 手动保存（createVersion=true）会创建 USER_EDIT 版本记录并使 current_version+1
     *
     * @throws org.lexagent.exception.BusinessException 版本冲突 / 状态不可编辑时抛出
     */
    DocumentVO saveContent(Long id, DocumentSaveDTO dto);

    /**
     * 用户确认文书：status → CONFIRMED，创建 USER_CONFIRM 版本记录
     */
    DocumentVO confirm(Long id);

    /**
     * 归档文书：status → ARCHIVED（归档后不可编辑）
     */
    void archive(Long id);

    /**
     * 已启用模板概要列表（文书类型选择用）
     */
    List<DocumentTemplateVO> listEnabledTemplates();

    // ==================== 版本管理（V3.0 阶段六） ====================

    /**
     * 版本列表（按版本号倒序，不携带内容）
     */
    List<org.lexagent.model.vo.DocumentVersionVO> listVersions(Long id);

    /**
     * 版本详情（含 contentJson 与审核结果）
     */
    org.lexagent.model.vo.DocumentVersionVO getVersion(Long id, Integer versionNo);

    /**
     * 恢复至历史版本：以该版本内容创建新版本（RESTORE，current_version+1）
     * 历史版本本身不被删除，可追溯（验收 21.4.7）
     */
    DocumentVO restoreVersion(Long id, Integer versionNo);
}
