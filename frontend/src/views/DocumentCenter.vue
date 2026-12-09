<template>
  <div class="page">
    <!-- 搜索与筛选 -->
    <div class="toolbar">
      <el-input
        v-model="filters.keyword"
        placeholder="按文书标题查询"
        clearable
        class="filter-input"
        @keyup.enter="doSearch"
      >
        <template #prefix><el-icon><Search /></el-icon></template>
      </el-input>
      <el-select v-model="filters.documentType" placeholder="文书类型" clearable class="filter-select">
        <el-option v-for="(label, code) in DOCUMENT_TYPE_LABELS" :key="code" :label="label" :value="code" />
      </el-select>
      <el-select v-model="filters.status" placeholder="文书状态" clearable class="filter-select">
        <el-option v-for="opt in DOC_STATUS_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
      </el-select>
      <el-button type="primary" @click="doSearch">查询</el-button>
    </div>

    <!-- 文书列表 -->
    <div class="card">
      <el-table :data="tableData" v-loading="loading" stripe>
        <el-table-column prop="title" label="文书标题" min-width="220" show-overflow-tooltip />
        <el-table-column prop="documentName" label="文书类型" width="150" />
        <el-table-column prop="status" label="文书状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="DOC_STATUS_TAG[row.status] || 'info'" effect="plain">
              {{ DOC_STATUS_LABELS[row.status] || row.status }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="reviewStatus" label="审核状态" width="110" align="center">
          <template #default="{ row }">
            <el-tag :type="DOC_REVIEW_STATUS_TAG[row.reviewStatus] || 'info'" effect="plain">
              {{ DOC_REVIEW_STATUS_LABELS[row.reviewStatus] || row.reviewStatus || '-' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="版本" width="80" align="center">
          <template #default="{ row }">v{{ row.currentVersion }}</template>
        </el-table-column>
        <el-table-column prop="updatedAt" label="最近更新" width="170">
          <template #default="{ row }">{{ formatDateTime(row.updatedAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="230" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" @click="openEditor(row)">编辑</el-button>
            <el-dropdown trigger="click" @command="(t) => handleExport(row, t)">
              <el-button link type="primary" :loading="exportingId === row.id">
                导出<el-icon class="el-icon--right"><ArrowDown /></el-icon>
              </el-button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="DOCX">导出 Word</el-dropdown-item>
                  <el-dropdown-item command="PDF">导出 PDF</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
            <el-button
              link
              type="warning"
              :disabled="row.status === DOC_STATUS.ARCHIVED"
              @click="doArchive(row)"
            >
              归档
            </el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无文书；在 AI 问诊页面对话生成法律文书后，会集中展示在这里" />
        </template>
      </el-table>
      <div class="pager">
        <el-pagination
          v-model:current-page="pageNum"
          v-model:page-size="pageSize"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next, jumper"
          background
        />
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, reactive } from 'vue'
import { useRouter } from 'vue-router'
import { Search, ArrowDown } from '@element-plus/icons-vue'
import { queryDocuments, archiveDocument, exportDocument, downloadExport, saveBlob } from '@/api/document'
import { useTable } from '@/composables/useTable'
import {
  DOCUMENT_TYPE_LABELS,
  DOC_STATUS,
  DOC_STATUS_LABELS,
  DOC_STATUS_TAG,
  DOC_REVIEW_STATUS_LABELS,
  DOC_REVIEW_STATUS_TAG,
  formatDateTime
} from '@/constants'

const router = useRouter()

// ===== 列表查询（useTable：分页+查询+loading 三合一） =====
const filters = reactive({ keyword: '', documentType: '', status: '' })
const { tableData, loading, pageNum, pageSize, total, search, refresh } = useTable(queryDocuments, {
  pageSize: 10
})

function doSearch() {
  search({
    keyword: filters.keyword || undefined,
    documentType: filters.documentType || undefined,
    status: filters.status || undefined
  })
}

// ===== 文书状态选项（排除中间态 GENERATING/REVIEWING） =====
const DOC_STATUS_OPTIONS = [
  { label: DOC_STATUS_LABELS[DOC_STATUS.NEEDS_INFO], value: DOC_STATUS.NEEDS_INFO },
  { label: DOC_STATUS_LABELS[DOC_STATUS.DRAFT], value: DOC_STATUS.DRAFT },
  { label: DOC_STATUS_LABELS[DOC_STATUS.CONFIRMED], value: DOC_STATUS.CONFIRMED },
  { label: DOC_STATUS_LABELS[DOC_STATUS.ARCHIVED], value: DOC_STATUS.ARCHIVED },
  { label: DOC_STATUS_LABELS[DOC_STATUS.FAILED], value: DOC_STATUS.FAILED }
]

// ===== 编辑：跳转问诊页并自动打开文书编辑器 =====
function openEditor(row) {
  router.push({ path: '/consult', query: { documentId: row.id } })
}

// ===== 导出（验收 21.5.7：待补充字段导出前提示） =====
const exportingId = ref(null)

async function handleExport(row, type) {
  if (exportingId.value) return
  const placeholderCount = row.missingFields?.length || 0
  if (placeholderCount > 0) {
    try {
      await ElMessageBox.confirm(
        `该文书含 ${placeholderCount} 处待补充字段，导出文件中对应位置将保留【待补充】占位符。是否继续导出？`,
        '导出提示',
        { confirmButtonText: '继续导出', cancelButtonText: '取消', type: 'warning' }
      )
    } catch {
      return
    }
  }
  exportingId.value = row.id
  try {
    const res = await exportDocument(row.id, type)
    const blob = await downloadExport(res.data.exportId)
    saveBlob(blob, res.data.fileName)
    ElMessage.success(`${type === 'PDF' ? 'PDF' : 'Word'} 文件导出成功`)
  } catch (err) {
    if (err?.fromBlob) {
      ElMessage.error(err.message)
    }
    // 其余错误拦截器已提示
  } finally {
    exportingId.value = null
  }
}

// ===== 归档 =====
async function doArchive(row) {
  try {
    await ElMessageBox.confirm(`确定归档文书「${row.title}」？归档后不可编辑。`, '归档确认', {
      confirmButtonText: '归档',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await archiveDocument(row.id)
    ElMessage.success('文书已归档')
    refresh()
  } catch {
    // 拦截器已提示
  }
}
</script>

<style scoped>
.filter-input {
  width: 220px;
}

.filter-select {
  width: 160px;
}

.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 14px;
}
</style>
