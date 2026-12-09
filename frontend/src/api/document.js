import request from './request'
import { fetchSSE } from '@/utils/sse'

// ===== 法律文书（V3.0） =====

/** 分页查询我的文书 */
export function queryDocuments(params, data) {
  return request.post('/document/page', data, { params })
}

/** 文书详情（含 Tiptap JSON 内容） */
export function getDocument(id) {
  return request.get(`/document/${id}`)
}

/**
 * 保存文书内容
 * @param {object} data { title?, contentJson, expectedVersion, createVersion }
 *   - 自动保存：createVersion=false，只更新内容
 *   - 手动保存：createVersion=true，创建版本记录（current_version+1）
 *   - expectedVersion 用于并发冲突检测，冲突时后端返回错误
 */
export function saveDocumentContent(id, data) {
  return request.put(`/document/${id}/content`, data)
}

/** 确认文书（status → CONFIRMED） */
export function confirmDocument(id) {
  return request.put(`/document/${id}/confirm`)
}

/** 归档文书 */
export function archiveDocument(id) {
  return request.put(`/document/${id}/archive`)
}

/** 已启用文书模板列表 */
export function listDocumentTemplates() {
  return request.get('/document/templates')
}

/**
 * 已启用文书类型概要（意图路由用）
 * 返回 [{ typeCode, typeName, intentKeywords }]，intentKeywords 逗号分隔。
 * 前端据此做关键词预路由，管理员新增类型后立即生效
 */
export function listDocumentTypes() {
  return request.get('/document/types')
}

/**
 * 对话式文书生成（SSE 流式）
 *
 * 事件序列：agent_start → agent_result → document_intent /
 * document_missing / document_review / document_card → done
 *
 * done 事件 data：{ assistantMessageId, status, documentId }
 *   - status=NOT_DOCUMENT：普通咨询
 *   - status=NEEDS_INFO：必填缺失，见 document_missing 事件的 missingFields
 *   - status=DRAFT：文书已生成，documentId 可打开编辑器
 *   - status=FAILED：生成失败
 *
 * 后端 @RequestParam 接收，FormData 字段可直接映射；fetchSSE 已支持 FormData。
 * @returns {AbortController}
 */
export function generateDocumentSSE(
  { conversationId, query, caseId, supplementaryInfo, skipMissing },
  { onEvent, onError, onClose } = {}
) {
  const form = new FormData()
  form.append('conversationId', conversationId)
  form.append('query', query)
  if (caseId) form.append('caseId', caseId)
  if (supplementaryInfo) form.append('supplementaryInfo', supplementaryInfo)
  if (skipMissing) form.append('skipMissing', 'true')
  return fetchSSE('/document/generate', form, { onEvent, onError, onClose })
}

// ===== 对话式修改（V3.0 阶段六） =====

/**
 * 对话式修改文书（SSE 流式，DOCUMENT 工作模式下使用）
 * 事件序列：agent_start → agent_result → document_review / document_card → done
 * done 事件 data：DocumentGenerateResult（status=DRAFT，携带新版本号 currentVersion）
 * @returns {AbortController}
 */
export function modifyDocumentSSE(
  documentId,
  { conversationId, query, caseId },
  { onEvent, onError, onClose } = {}
) {
  const form = new FormData()
  form.append('query', query)
  if (conversationId) form.append('conversationId', conversationId)
  if (caseId) form.append('caseId', caseId)
  return fetchSSE(`/document/${documentId}/modify`, form, { onEvent, onError, onClose })
}

// ===== 版本管理（V3.0 阶段六） =====

/** 版本列表（按版本号倒序，不携带内容） */
export function listDocumentVersions(id) {
  return request.get(`/document/${id}/versions`)
}

/** 版本详情（含 contentJson 与审核结果） */
export function getDocumentVersion(id, versionNo) {
  return request.get(`/document/${id}/versions/${versionNo}`)
}

/** 恢复至历史版本（创建 RESTORE 新版本，历史保留） */
export function restoreDocumentVersion(id, versionNo) {
  return request.post(`/document/${id}/versions/${versionNo}/restore`)
}

// ===== 文书导出（V3.0 阶段五） =====

/**
 * 导出文书文件
 * @param {number} id 文书ID
 * @param {'DOCX'|'PDF'} exportType 导出类型
 * @returns {Promise<{data:{exportId,fileName,fileSize,placeholderCount,...}}>}
 */
export function exportDocument(id, exportType) {
  return request.post(`/document/${id}/export`, null, { params: { exportType } })
}

/**
 * 下载导出文件（二进制流）
 * 服务端返回原始字节流（非 Result 包装），响应拦截器直接透传 Blob；
 * 若后端返回 JSON 错误（如无权下载/文件失效），识别后转抛业务错误
 * @returns {Promise<Blob>}
 */
export function downloadExport(exportId) {
  return request.get(`/document/export/${exportId}/download`, { responseType: 'blob' }).then((res) => {
    const blob = res.data
    if (blob && blob.type === 'application/json') {
      return blob.text().then((text) => {
        let msg = '下载失败'
        try {
          msg = JSON.parse(text).msg || msg
        } catch {
          // 保留默认提示
        }
        const err = new Error(msg)
        err.fromBlob = true // 拦截器未提示过，由调用方负责提示
        throw err
      })
    }
    return blob
  })
}

/** 触发浏览器保存文件 */
export function saveBlob(blob, fileName) {
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = fileName || 'download'
  document.body.appendChild(a)
  a.click()
  a.remove()
  URL.revokeObjectURL(url)
}

// ===== 管理端：文书模板管理（V3.0，仅管理员） =====

/** 管理端模板列表（类型字典+最新模板联查） */
export function adminListTemplates() {
  return request.get('/document/template/admin/list')
}

/** 新增文书类型与模板（类型字典+模板一体保存） */
export function createDocumentTemplate(data) {
  return request.post('/document/template', data)
}

/** 更新文书类型与模板（模板版本自动+1） */
export function updateDocumentTemplate(data) {
  return request.put('/document/template', data)
}

/** 停用文书类型及其全部模板 */
export function disableDocumentTemplate(typeCode) {
  return request.put(`/document/template/${typeCode}/disable`)
}

/** 模板使用统计（按类型聚合文书数据） */
export function templateUsageStats() {
  return request.get('/document/template/admin/stats')
}

/**
 * 模板样例导出（预览文书效果）：用真实导出渲染器渲染模板骨架
 * 返回 Blob（直接文件流）；JSON 错误识别后转抛 err.fromBlob
 */
export function sampleExport(typeCode, exportType) {
  return request.post(`/document/template/${typeCode}/sample-export`, null, {
    params: { exportType },
    responseType: 'blob'
  }).then((res) => {
    const blob = res.data
    if (blob && blob.type === 'application/json') {
      return blob.text().then((text) => {
        let msg = '样例导出失败'
        try {
          msg = JSON.parse(text).msg || msg
        } catch {
          // 保留默认提示
        }
        const err = new Error(msg)
        err.fromBlob = true
        throw err
      })
    }
    return blob
  })
}
