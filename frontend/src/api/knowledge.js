import request from './request'

// ===== 数据集管理 =====

export function createDataset(data) {
  return request.post('/knowledge/dataset', data)
}

export function queryDatasets(params, data) {
  return request.post('/knowledge/dataset/page', data, { params })
}

export function getDataset(id) {
  return request.get(`/knowledge/dataset/${id}`)
}

export function updateDataset(data) {
  return request.put('/knowledge/dataset', data)
}

export function deleteDataset(id) {
  return request.delete(`/knowledge/dataset/${id}`)
}

// ===== 文件管理 =====

export function uploadFile(datasetId, file) {
  const formData = new FormData()
  formData.append('file', file)
  return request.post('/knowledge/file/upload', formData, {
    params: { datasetId },
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 120000
  })
}

export function queryFiles(params, data) {
  return request.post('/knowledge/file/page', data, { params })
}

export function getFile(id) {
  return request.get(`/knowledge/file/${id}`)
}

export function deleteFile(id) {
  return request.delete(`/knowledge/file/${id}`)
}

// ===== 知识检索 =====

export function basicSearch(params) {
  return request.post('/knowledge/search', null, { params })
}

export function hybridSearch(params) {
  return request.post('/knowledge/search/hybrid', null, { params })
}

export function getOcrStatus() {
  return request.get('/knowledge/ocr/status')
}

// ===== V2.0 第十章：知识库管理优化 =====

/** KB-001：重试失败文件 */
export function retryFile(id) {
  return request.post(`/knowledge/file/${id}/retry`, null, { timeout: 30000 })
}

/** KB-002：文件处理详情（分阶段状态/耗时/重试次数） */
export function getFileDetail(id) {
  return request.get(`/knowledge/file/${id}/detail`)
}

/** KB-004：提交检索结果相关性评价 */
export function submitSearchFeedback(data) {
  return request.post('/knowledge/search/feedback', data)
}

/** KB-004：检索评价统计（管理员） */
export function getSearchFeedbackStatistics() {
  return request.get('/knowledge/search/feedback/statistics')
}
