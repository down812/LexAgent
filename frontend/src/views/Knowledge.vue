<template>
  <div class="page-container knowledge-page">
    <div class="page-header">
      <div class="page-header-icon"><el-icon><FolderOpened /></el-icon></div>
      <div class="page-header-text">
        <h2>知识库管理</h2>
        <p>管理法律知识数据集与文档，为检索增强生成（RAG）提供知识支撑</p>
      </div>
    </div>

    <el-tabs v-model="activeTab" class="knowledge-tabs">
      <!-- 数据集 -->
      <el-tab-pane label="数据集" name="datasets">
        <div class="card">
          <div class="toolbar">
            <el-form :inline="true" @submit.prevent>
              <el-form-item label="名称">
                <el-input v-model="dsQuery.name" placeholder="知识库名称" clearable style="width: 200px" @keyup.enter="searchDatasets" />
              </el-form-item>
              <el-form-item label="领域">
                <el-select v-model="dsQuery.domain" placeholder="全部" clearable style="width: 150px">
                  <el-option v-for="d in LEGAL_DOMAINS" :key="d.value" :label="d.label" :value="d.value" />
                </el-select>
              </el-form-item>
              <el-button type="primary" @click="searchDatasets">查询</el-button>
              <el-button type="success" @click="openDatasetDialog(null)">
                <el-icon><Plus /></el-icon> 新建知识库
              </el-button>
            </el-form>
          </div>

          <el-table :data="datasets" v-loading="dsLoading">
            <el-table-column prop="id" label="ID" width="70" />
            <el-table-column prop="name" label="名称" min-width="140">
              <template #default="{ row }">
                <span class="ds-name">{{ row.name }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="domain" label="领域" width="120">
              <template #default="{ row }">
                <el-tag size="small" effect="plain">{{ row.domain }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="description" label="描述" min-width="200" show-overflow-tooltip />
            <el-table-column prop="fileCount" label="文件数" width="90" align="center">
              <template #default="{ row }">
                <el-tag size="small" type="info" effect="plain" round>{{ row.fileCount }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="createdAt" label="创建时间" width="160">
              <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
            </el-table-column>
            <el-table-column label="操作" width="190" fixed="right">
              <template #default="{ row }">
                <el-button text type="primary" @click="viewFiles(row)">文件</el-button>
                <el-button text type="warning" @click="openDatasetDialog(row)">编辑</el-button>
                <el-button text type="danger" @click="removeDataset(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>

          <div class="pager">
            <el-pagination
              v-model:current-page="dsPageNum"
              v-model:page-size="dsPageSize"
              :total="dsTotal"
              layout="total, prev, pager, next"
              @current-change="loadDatasets"
            />
          </div>
        </div>
      </el-tab-pane>

      <!-- 文件管理 -->
      <el-tab-pane label="文件管理" name="files">
        <div class="card">
          <div class="toolbar">
            <el-form :inline="true" @submit.prevent>
              <el-form-item label="知识库">
                <el-select v-model="fileQuery.datasetId" placeholder="全部" clearable style="width: 190px" @change="searchFiles">
                  <el-option v-for="d in datasets" :key="d.id" :label="d.name" :value="d.id" />
                </el-select>
              </el-form-item>
              <el-form-item label="状态">
                <el-select v-model="fileQuery.status" placeholder="全部" clearable style="width: 140px" @change="searchFiles">
                  <el-option
                    v-for="(label, key) in FILE_STATUS_LABELS"
                    :key="key"
                    :label="label"
                    :value="key"
                  />
                </el-select>
              </el-form-item>
              <el-button type="primary" @click="searchFiles">查询</el-button>
              <el-upload
                :show-file-list="false"
                :before-upload="beforeUpload"
                accept=".pdf,.docx,.txt,.md,.jpg,.jpeg,.png"
                style="display: inline-block; margin-left: 8px"
              >
                <el-button type="success">
                  <el-icon><Upload /></el-icon> 上传文件
                </el-button>
              </el-upload>
            </el-form>
          </div>

          <el-table :data="files" v-loading="fileLoading">
            <el-table-column prop="id" label="ID" width="70" />
            <el-table-column prop="fileName" label="文件名" min-width="200" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="file-name"><el-icon><Document /></el-icon> {{ row.fileName }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="fileType" label="类型" width="80">
              <template #default="{ row }">
                <el-tag size="small" type="info" effect="plain">{{ row.fileType }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="status" label="状态" width="100">
              <template #default="{ row }">
                <el-tag :type="FILE_STATUS_TAG[row.status]" size="small">
                  {{ FILE_STATUS_LABELS[row.status] || row.status }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="chunkCount" label="Chunk数" width="90" align="center" />
            <el-table-column prop="durationMs" label="耗时" width="90" align="center">
              <template #default="{ row }">{{ row.durationMs != null ? row.durationMs + 'ms' : '-' }}</template>
            </el-table-column>
            <el-table-column prop="retryCount" label="重试" width="70" align="center">
              <template #default="{ row }">{{ row.retryCount || 0 }}</template>
            </el-table-column>
            <el-table-column prop="errorMsg" label="错误信息" min-width="140" show-overflow-tooltip />
            <el-table-column prop="uploadTime" label="上传时间" width="160">
              <template #default="{ row }">{{ formatDateTime(row.uploadTime) }}</template>
            </el-table-column>
            <el-table-column label="操作" width="185" fixed="right">
              <template #default="{ row }">
                <el-button text type="primary" @click="refreshFile(row)">刷新</el-button>
                <el-button text type="primary" @click="openFileDetail(row)">详情</el-button>
                <el-button v-if="row.status === 'FAILED'" text type="warning" @click="doRetry(row)">重试</el-button>
                <el-button text type="danger" @click="removeFile(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>

          <div class="pager">
            <el-pagination
              v-model:current-page="filePageNum"
              v-model:page-size="filePageSize"
              :total="fileTotal"
              layout="total, prev, pager, next"
              @current-change="loadFiles"
            />
          </div>
        </div>
      </el-tab-pane>

      <!-- 检索测试（KB-004） -->
      <el-tab-pane label="检索测试" name="search-test">
        <div class="card">
          <div class="search-test-form">
            <el-input
              v-model="searchForm.query"
              placeholder="输入检索测试语句，如：用人单位拖欠工资怎么处理"
              clearable
              style="flex: 1"
              @keyup.enter="runSearch('hybrid')"
            />
            <span class="st-label">Top-K</span>
            <el-input-number v-model="searchForm.topK" :min="1" :max="20" style="width: 90px" />
            <el-select v-model="searchForm.datasetId" placeholder="全部知识库" clearable style="width: 170px">
              <el-option v-for="d in datasets" :key="d.id" :label="d.name" :value="d.id" />
            </el-select>
            <el-button :loading="searching === 'basic'" @click="runSearch('basic')">基础向量检索</el-button>
            <el-button type="primary" :loading="searching === 'hybrid'" @click="runSearch('hybrid')">混合检索</el-button>
          </div>

          <!-- 命中情况统计 + 耗时 -->
          <div class="st-meta" v-if="searchStats">
            <el-tag size="small" effect="plain">评价总数 {{ searchStats.totalCount }}</el-tag>
            <el-tag size="small" type="success" effect="plain">相关 {{ searchStats.relevantCount }}</el-tag>
            <el-tag size="small" type="danger" effect="plain">不相关 {{ searchStats.irrelevantCount }}</el-tag>
            <el-tag size="small" :type="searchStats.relevanceRate >= 60 ? 'success' : 'warning'">
              相关率 {{ searchStats.relevanceRate }}%
            </el-tag>
            <el-tag v-if="lastSearchMeta" size="small" type="info" effect="plain">
              {{ lastSearchMeta.mode }} {{ lastSearchMeta.count }} 条 · 耗时 {{ lastSearchMeta.elapsed }}ms
            </el-tag>
          </div>
          <div v-else class="st-meta"><el-tag size="small" type="info" effect="plain">暂无评价数据</el-tag></div>

          <el-table :data="searchResults" v-loading="!!searching" stripe>
            <el-table-column prop="lawName" label="法律名称" min-width="150" show-overflow-tooltip />
            <el-table-column prop="articleNo" label="条款" width="110" />
            <el-table-column prop="chapter" label="章节" width="110" show-overflow-tooltip>
              <template #default="{ row }">{{ row.chapter || '-' }}</template>
            </el-table-column>
            <el-table-column prop="matchType" label="匹配方式" width="100" align="center">
              <template #default="{ row }">
                <el-tag size="small" :type="row.matchType === 'HYBRID' ? 'success' : row.matchType === 'VECTOR' ? 'primary' : 'warning'" effect="plain">
                  {{ row.matchType }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="分数" width="90" align="center">
              <template #default="{ row }">{{ formatScore(row) }}</template>
            </el-table-column>
            <el-table-column label="来源文件" width="150" show-overflow-tooltip>
              <template #default="{ row }">{{ row.sourceFileName || '-' }}</template>
            </el-table-column>
            <el-table-column prop="content" label="条款内容" min-width="260" show-overflow-tooltip />
            <el-table-column label="相关性评价" width="150" align="center" fixed="right">
              <template #default="{ row }">
                <el-button size="small" type="success" plain @click="rateSearch(row, 1)">相关</el-button>
                <el-button size="small" type="danger" plain @click="rateSearch(row, 0)">不相关</el-button>
              </template>
            </el-table-column>
            <template #empty><el-empty description="输入查询语句并选择检索方式" /></template>
          </el-table>
        </div>
      </el-tab-pane>

      <!-- OCR 服务 -->
      <el-tab-pane label="OCR 服务" name="ocr">
        <div class="card">
          <div class="ocr-status-card" :class="{ online: ocrStatus.available }">
            <div class="ocr-status-icon" :class="{ online: ocrStatus.available }">
              <el-icon :size="34">
                <component :is="ocrStatus.available ? 'CircleCheck' : 'CircleClose'" />
              </el-icon>
            </div>
            <div class="ocr-status-info">
              <h3>{{ ocrStatus.available ? 'OCR 服务在线' : 'OCR 服务离线' }}</h3>
              <p>{{ ocrStatus.message || '独立 Python OCR 微服务（PaddleOCR），为图片与扫描件提供文字识别能力' }}</p>
              <div class="ocr-tags">
                <el-tag :type="ocrStatus.enabled ? 'success' : 'info'" effect="plain">enabled: {{ ocrStatus.enabled }}</el-tag>
                <el-tag :type="ocrStatus.available ? 'success' : 'danger'" effect="plain">available: {{ ocrStatus.available }}</el-tag>
              </div>
            </div>
            <el-button @click="loadOcrStatus">刷新状态</el-button>
          </div>
        </div>
      </el-tab-pane>
    </el-tabs>

    <!-- 数据集表单对话框 -->
    <el-dialog v-model="dsDialogVisible" :title="editingDs.id ? '编辑知识库' : '新建知识库'" width="500">
      <el-form :model="editingDs" label-width="80px">
        <el-form-item label="名称" required>
          <el-input v-model="editingDs.name" placeholder="知识库名称" />
        </el-form-item>
        <el-form-item label="领域" required>
          <el-select v-model="editingDs.domain" placeholder="选择法律领域" style="width: 100%">
            <el-option v-for="d in LEGAL_DOMAINS" :key="d.value" :label="d.label" :value="d.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="描述">
          <el-input v-model="editingDs.description" type="textarea" :rows="3" placeholder="简要描述该知识库的用途与内容范围" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dsDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="saveDataset">保存</el-button>
      </template>
    </el-dialog>

    <!-- 文件处理详情弹窗（KB-002） -->
    <el-dialog v-model="detailVisible" title="文件处理详情" width="620">
      <el-descriptions v-if="fileDetail" :column="2" border size="small">
        <el-descriptions-item label="文件名" :span="2">{{ fileDetail.fileName }}</el-descriptions-item>
        <el-descriptions-item label="文件类型">{{ fileDetail.fileType }}</el-descriptions-item>
        <el-descriptions-item label="总状态">
          <el-tag :type="FILE_STATUS_TAG[fileDetail.status]" size="small">
            {{ FILE_STATUS_LABELS[fileDetail.status] || fileDetail.status }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="所属知识库" :span="2">{{ fileDetail.datasetName || fileDetail.datasetId }}</el-descriptions-item>
        <el-descriptions-item label="OCR 状态">
          <el-tag :type="stageTag(fileDetail.ocrStatus)" size="small" effect="plain">{{ fileDetail.ocrStatus || '-' }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="文档解析状态">
          <el-tag :type="stageTag(fileDetail.parseStatus)" size="small" effect="plain">{{ fileDetail.parseStatus || '-' }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="法律结构化状态">
          <el-tag :type="stageTag(fileDetail.structureStatus)" size="small" effect="plain">{{ fileDetail.structureStatus || '-' }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="向量化状态">
          <el-tag :type="stageTag(fileDetail.vectorStatus)" size="small" effect="plain">{{ fileDetail.vectorStatus || '-' }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="Chunk 数量">{{ fileDetail.chunkCount ?? '-' }}</el-descriptions-item>
        <el-descriptions-item label="处理耗时">{{ fileDetail.durationMs != null ? fileDetail.durationMs + ' ms' : '-' }}</el-descriptions-item>
        <el-descriptions-item label="重试次数">{{ fileDetail.retryCount ?? 0 }}</el-descriptions-item>
        <el-descriptions-item label="上传时间">{{ formatDateTime(fileDetail.uploadTime) }}</el-descriptions-item>
        <el-descriptions-item label="失败原因" :span="2">
          <span :class="{ 'detail-error': fileDetail.errorMsg }">{{ fileDetail.errorMsg || '-' }}</span>
        </el-descriptions-item>
      </el-descriptions>
    </el-dialog>

    <!-- 上传文件对话框 -->
    <el-dialog v-model="uploadDialogVisible" title="上传文件" width="420">
      <el-form label-width="80px">
        <el-form-item label="知识库" required>
          <el-select v-model="uploadTarget.datasetId" placeholder="选择目标知识库" style="width: 100%">
            <el-option v-for="d in datasets" :key="d.id" :label="d.name" :value="d.id" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="uploadTarget.file" label="文件">
          <span>{{ uploadTarget.file.name }} ({{ formatSize(uploadTarget.file.size) }})</span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="uploadDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="uploading" @click="doUpload">上传</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { FolderOpened, Plus, Upload, Document } from '@element-plus/icons-vue'
import {
  queryDatasets,
  createDataset,
  updateDataset,
  deleteDataset,
  queryFiles,
  deleteFile,
  getFile,
  uploadFile,
  getOcrStatus,
  retryFile,
  getFileDetail,
  basicSearch,
  hybridSearch,
  submitSearchFeedback,
  getSearchFeedbackStatistics
} from '@/api/knowledge'

const activeTab = ref('datasets')

// ===== 数据集 =====
const dsLoading = ref(false)
const datasets = ref([])
const dsTotal = ref(0)
const dsPageNum = ref(1)
const dsPageSize = ref(20)
const dsQuery = reactive({ name: '', domain: '' })
const dsDialogVisible = ref(false)
const editingDs = reactive({ id: null, name: '', domain: '', description: '' })

async function loadDatasets() {
  dsLoading.value = true
  try {
    const res = await queryDatasets(
      { pageNum: dsPageNum.value, pageSize: dsPageSize.value },
      { ...dsQuery }
    )
    if (res.code === 1) {
      datasets.value = res.data?.rows || []
      dsTotal.value = res.data?.total || 0
    }
  } catch {
    // 忽略
  } finally {
    dsLoading.value = false
  }
}

function searchDatasets() {
  dsPageNum.value = 1
  loadDatasets()
}

function openDatasetDialog(row) {
  if (row) {
    Object.assign(editingDs, {
      id: row.id,
      name: row.name,
      domain: row.domain,
      description: row.description || ''
    })
  } else {
    Object.assign(editingDs, { id: null, name: '', domain: '', description: '' })
  }
  dsDialogVisible.value = true
}

async function saveDataset() {
  if (!editingDs.name || !editingDs.domain) {
    ElMessage.warning('请填写名称和领域')
    return
  }
  try {
    if (editingDs.id) {
      await updateDataset(editingDs)
      ElMessage.success('修改成功')
    } else {
      await createDataset(editingDs)
      ElMessage.success('创建成功')
    }
    dsDialogVisible.value = false
    loadDatasets()
  } catch {
    // 忽略
  }
}

async function removeDataset(row) {
  try {
    await ElMessageBox.confirm(`确定删除知识库「${row.name}」？`, '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await deleteDataset(row.id)
    ElMessage.success('已删除')
    loadDatasets()
  } catch {
    // 忽略
  }
}

function viewFiles(row) {
  activeTab.value = 'files'
  fileQuery.datasetId = row.id
  searchFiles()
}

// ===== 文件 =====
const fileLoading = ref(false)
const files = ref([])
const fileTotal = ref(0)
const filePageNum = ref(1)
const filePageSize = ref(20)
const fileQuery = reactive({ datasetId: null, status: '' })
const uploadDialogVisible = ref(false)
const uploadTarget = reactive({ datasetId: null, file: null })
const uploading = ref(false)

async function loadFiles() {
  fileLoading.value = true
  try {
    const res = await queryFiles(
      { pageNum: filePageNum.value, pageSize: filePageSize.value },
      { ...fileQuery }
    )
    if (res.code === 1) {
      files.value = res.data?.rows || []
      fileTotal.value = res.data?.total || 0
    }
  } catch {
    // 忽略
  } finally {
    fileLoading.value = false
  }
}

function searchFiles() {
  filePageNum.value = 1
  loadFiles()
}

function beforeUpload(file) {
  uploadTarget.file = file
  if (!uploadTarget.datasetId) {
    uploadDialogVisible.value = true
  } else {
    doUpload()
  }
  return false
}

async function doUpload() {
  if (!uploadTarget.datasetId) {
    ElMessage.warning('请选择目标知识库')
    return
  }
  uploading.value = true
  try {
    const res = await uploadFile(uploadTarget.datasetId, uploadTarget.file)
    if (res.code === 1) {
      ElMessage.success('上传成功，正在后台解析')
      uploadDialogVisible.value = false
      uploadTarget.file = null
      loadFiles()
    }
  } catch {
    // 忽略
  } finally {
    uploading.value = false
  }
}

async function refreshFile(row) {
  try {
    const res = await getFile(row.id)
    if (res.code === 1) {
      const idx = files.value.findIndex((f) => f.id === row.id)
      if (idx >= 0) Object.assign(files.value[idx], res.data)
      ElMessage.success('状态已刷新')
    }
  } catch {
    // 忽略
  }
}

async function removeFile(row) {
  try {
    await ElMessageBox.confirm(`确定删除文件「${row.fileName}」？`, '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await deleteFile(row.id)
    ElMessage.success('已删除')
    loadFiles()
    loadDatasets()
  } catch {
    // 忽略
  }
}

// ===== KB-001 重试 / KB-002 详情 =====
const detailVisible = ref(false)
const fileDetail = ref(null)

async function doRetry(row) {
  try {
    await ElMessageBox.confirm(
      `重新处理文件「${row.fileName}」？系统将清理旧向量数据后重跑解析链路。`,
      '重试确认',
      { type: 'warning' }
    )
  } catch {
    return
  }
  try {
    const res = await retryFile(row.id)
    if (res.code === 1) {
      ElMessage.success('已触发重试，请稍后刷新查看状态')
      loadFiles()
    }
  } catch {
    // 错误已在拦截器提示（如文件不存在）
  }
}

function stageTag(status) {
  if (status === 'SUCCESS') return 'success'
  if (status === 'PROCESSING') return 'warning'
  if (status === 'FAILED') return 'danger'
  return 'info'
}

async function openFileDetail(row) {
  detailVisible.value = true
  try {
    const res = await getFileDetail(row.id)
    if (res.code === 1) fileDetail.value = res.data
  } catch {
    // 忽略
  }
}

// ===== KB-004 检索测试 =====
const searchForm = reactive({ query: '', topK: 5, datasetId: null })
const searching = ref('')
const searchResults = ref([])
const lastSearchMeta = ref(null)
const searchStats = ref(null)

function formatScore(row) {
  const s = row.rerankScore ?? row.rrfScore ?? row.vectorScore ?? row.keywordScore
  return s != null ? Number(s).toFixed(3) : '-'
}

async function runSearch(mode) {
  if (!searchForm.query.trim()) {
    ElMessage.warning('请输入检索测试语句')
    return
  }
  searching.value = mode
  const start = performance.now()
  try {
    const params = {
      query: searchForm.query.trim(),
      topK: searchForm.topK
    }
    if (searchForm.datasetId) params.datasetId = searchForm.datasetId
    const res = mode === 'basic' ? await basicSearch(params) : await hybridSearch(params)
    if (res.code === 1) {
      searchResults.value = res.data || []
      lastSearchMeta.value = {
        mode: mode === 'basic' ? '向量检索' : '混合检索',
        count: searchResults.value.length,
        elapsed: Math.round(performance.now() - start)
      }
    }
  } catch {
    // 错误已在拦截器提示
  } finally {
    searching.value = ''
  }
}

async function rateSearch(row, rating) {
  try {
    const res = await submitSearchFeedback({
      queryText: searchForm.query.trim(),
      lawName: row.lawName,
      articleNo: row.articleNo,
      rating
    })
    if (res.code === 1) {
      ElMessage.success(rating === 1 ? '已标记为相关' : '已标记为不相关')
      loadSearchStats()
    }
  } catch {
    // 忽略
  }
}

async function loadSearchStats() {
  try {
    const res = await getSearchFeedbackStatistics()
    if (res.code === 1) searchStats.value = res.data
  } catch {
    searchStats.value = null // 非管理员无统计权限，静默
  }
}

// ===== OCR 状态 =====
const ocrStatus = reactive({ enabled: false, available: false, message: '' })

async function loadOcrStatus() {
  try {
    const res = await getOcrStatus()
    if (res.code === 1) {
      Object.assign(ocrStatus, res.data)
    }
  } catch {
    // 忽略
  }
}

onMounted(() => {
  loadDatasets()
  loadFiles()
  loadOcrStatus()
  loadSearchStats()
})
</script>

<style scoped>
.knowledge-page {
  height: 100%;
  overflow-y: auto;
}
.knowledge-tabs {
  background: transparent;
}
.knowledge-tabs :deep(.el-tabs__item) {
  font-size: 14px;
  padding: 0 24px;
  height: 42px;
}
.ds-name {
  font-weight: 600;
  color: var(--color-primary);
}
.file-name {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.file-name .el-icon {
  color: var(--color-text-muted);
  flex-shrink: 0;
}
/* 检索测试（KB-004） */
.search-test-form {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
}
.st-label {
  font-size: 13px;
  color: var(--color-text-secondary);
  white-space: nowrap;
}
.st-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
  flex-wrap: wrap;
}
.detail-error {
  color: var(--color-danger);
}
/* OCR 状态卡片 */
.ocr-status-card {
  display: flex;
  align-items: center;
  gap: 22px;
  padding: 24px;
  border-radius: 12px;
  background: #fafbfc;
  border: 1px solid var(--color-border-light);
}
.ocr-status-card.online {
  background: linear-gradient(90deg, rgba(103, 194, 58, 0.05) 0%, #fafbfc 60%);
  border-color: rgba(103, 194, 58, 0.2);
}
.ocr-status-icon {
  width: 64px;
  height: 64px;
  border-radius: 16px;
  background: #eef2f7;
  color: var(--color-text-muted);
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}
.ocr-status-icon.online {
  background: rgba(103, 194, 58, 0.12);
  color: var(--color-success);
}
.ocr-status-info {
  flex: 1;
}
.ocr-status-info h3 {
  font-size: 17px;
  font-weight: 600;
  color: var(--color-primary);
  margin-bottom: 6px;
}
.ocr-status-info p {
  font-size: 13px;
  color: var(--color-text-secondary);
  line-height: 1.7;
}
.ocr-tags {
  margin-top: 10px;
  display: flex;
  gap: 8px;
}
</style>
