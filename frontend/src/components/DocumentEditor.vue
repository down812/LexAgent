<template>
  <div class="document-editor">
    <!-- 顶部工具栏 -->
    <div class="editor-toolbar">
      <div class="toolbar-left">
        <el-input
          v-model="localTitle"
          class="title-input"
          placeholder="文书标题"
          @change="onTitleChange"
        />
      </div>
      <div class="toolbar-divider" />

      <el-tooltip content="撤销" placement="bottom">
        <button
          class="tool-btn"
          :disabled="!editorState.canUndo"
          @click="editor?.chain().focus().undo().run()"
        >
          <el-icon><RefreshLeft /></el-icon>
        </button>
      </el-tooltip>
      <el-tooltip content="重做" placement="bottom">
        <button
          class="tool-btn"
          :disabled="!editorState.canRedo"
          @click="editor?.chain().focus().redo().run()"
        >
          <el-icon><RefreshRight /></el-icon>
        </button>
      </el-tooltip>

      <div class="toolbar-divider" />

      <button
        class="tool-btn"
        :class="{ active: editorState.isParagraph }"
        title="正文"
        @click="editor?.chain().focus().setParagraph().run()"
      >
        正文
      </button>
      <button
        v-for="lv in [1, 2, 3]"
        :key="lv"
        class="tool-btn"
        :class="{ active: editorState.headingLevel === lv }"
        :title="`标题${lv}`"
        @click="editor?.chain().focus().toggleHeading({ level: lv }).run()"
      >
        H{{ lv }}
      </button>

      <div class="toolbar-divider" />

      <button
        class="tool-btn"
        :class="{ active: editorState.isBulletList }"
        title="无序列表"
        @click="editor?.chain().focus().toggleBulletList().run()"
      >
        <el-icon><List /></el-icon>
      </button>
      <button
        class="tool-btn"
        :class="{ active: editorState.isActiveOrdered }"
        title="有序列表"
        @click="editor?.chain().focus().toggleOrderedList().run()"
      >
        <el-icon><Memo /></el-icon>
      </button>

      <div class="toolbar-spacer" />

      <div class="toolbar-right">
        <span class="save-state" :class="documentStore.saveState">
          <el-icon v-if="documentStore.saveState === 'saving'" class="rotating"><Loading /></el-icon>
          <el-icon v-else-if="documentStore.saveState === 'saved'"><CircleCheck /></el-icon>
          <el-icon v-else-if="documentStore.saveState === 'error'"><CircleClose /></el-icon>
          {{ saveStateText }}
        </span>
        <el-button size="small" :loading="saving" :disabled="!dirty" @click="manualSave">
          保存
        </el-button>
        <el-button size="small" @click="openVersionPanel">
          <el-icon><Clock /></el-icon>
          版本历史
        </el-button>
        <el-button
          size="small"
          type="success"
          :loading="confirming"
          :disabled="document.status === DOC_STATUS.CONFIRMED"
          @click="onConfirm"
        >
          {{ document.status === DOC_STATUS.CONFIRMED ? '已确认' : '确认文书' }}
        </el-button>
      </div>
    </div>

    <!-- 版本历史对话框（V3.0 阶段六） -->
    <el-dialog v-model="versionVisible" title="版本历史" width="680px">
      <el-table :data="versions" v-loading="versionLoading" size="small" max-height="420">
        <el-table-column label="版本" width="80">
          <template #default="{ row }">v{{ row.versionNo }}</template>
        </el-table-column>
        <el-table-column label="类型" width="110">
          <template #default="{ row }">{{ DOC_CHANGE_TYPE_LABELS[row.changeType] || row.changeType }}</template>
        </el-table-column>
        <el-table-column prop="changeSummary" label="说明" min-width="220" show-overflow-tooltip />
        <el-table-column prop="createdAt" label="时间" width="160" />
        <el-table-column label="操作" width="100">
          <template #default="{ row }">
            <el-button
              link
              size="small"
              type="primary"
              :disabled="row.versionNo === document.currentVersion"
              @click="onRestore(row)"
            >
              {{ row.versionNo === document.currentVersion ? '当前' : '恢复' }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button size="small" @click="versionVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- 编辑区 -->
    <div class="editor-body">
      <EditorContent :editor="editor" class="editor-content" />
    </div>
  </div>
</template>

<script setup>
import { useEditor, EditorContent } from '@tiptap/vue-3'
import StarterKit from '@tiptap/starter-kit'
import {
  getDocument,
  saveDocumentContent,
  confirmDocument,
  listDocumentVersions,
  restoreDocumentVersion
} from '@/api/document'
import { DOC_STATUS, DOC_CHANGE_TYPE_LABELS } from '@/constants'

const props = defineProps({
  /** DocumentVO（来自 documentStore.currentDocument） */
  document: { type: Object, required: true }
})

const emit = defineEmits(['saved', 'confirmed'])

const documentStore = useDocumentStore()

const dirty = ref(false)
const saving = ref(false)
const confirming = ref(false)
const localTitle = ref(props.document.title || '')

// 版本历史面板（V3.0 阶段六）
const versionVisible = ref(false)
const versionLoading = ref(false)
const versions = ref([])

// 本地已应用版本号：用于区分"本地保存导致的版本号变化"（无需重载）
// 与"外部变更（AI 修改/版本恢复）"（需重载内容）
let appliedVersion = props.document.currentVersion

// 编辑器状态快照（transaction 时刷新，驱动工具栏高亮/禁用）
const editorState = ref({ canUndo: false, canRedo: false, headingLevel: 0, isParagraph: true, isBulletList: false, isActiveOrdered: false })

let autoSaveTimer = null
/** 自动保存防抖间隔（停止编辑 3 秒后触发，需求 13.2.4） */
const AUTO_SAVE_DELAY = 3000

const editor = useEditor({
  content: parseContent(props.document.contentJson),
  extensions: [
    StarterKit.configure({
      // 文书结构由标题+列表构成，不启用代码块与引用
      codeBlock: false,
      blockquote: false
    })
  ],
  editorProps: {
    attributes: {
      class: 'tiptap-prose'
    }
  },
  onUpdate() {
    dirty.value = true
    refreshEditorState()
    scheduleAutoSave()
  },
  onTransaction() {
    refreshEditorState()
  }
})

function parseContent(contentJson) {
  if (!contentJson) return { type: 'doc', content: [] }
  try {
    return JSON.parse(contentJson)
  } catch {
    return { type: 'doc', content: [{ type: 'paragraph', content: [{ type: 'text', text: contentJson }] }] }
  }
}

function refreshEditorState() {
  if (!editor.value) return
  const e = editor.value
  editorState.value = {
    canUndo: e.can().undo(),
    canRedo: e.can().redo(),
    headingLevel: e.isActive('heading', { level: 1 }) ? 1 : e.isActive('heading', { level: 2 }) ? 2 : e.isActive('heading', { level: 3 }) ? 3 : 0,
    isParagraph: e.isActive('paragraph') && !e.isActive('heading'),
    isBulletList: e.isActive('bulletList'),
    isActiveOrdered: e.isActive('orderedList')
  }
}

// ========== 自动保存 ==========

function scheduleAutoSave() {
  if (autoSaveTimer) clearTimeout(autoSaveTimer)
  autoSaveTimer = setTimeout(() => {
    autoSave()
  }, AUTO_SAVE_DELAY)
}

/** 自动保存：只更新内容，不创建版本记录（需求 13.2.5） */
async function autoSave() {
  if (!dirty.value || !editor.value || saving.value) return
  await doSave(false)
}

/** 手动保存：更新内容+标题，创建 USER_EDIT 版本记录（current_version+1） */
async function manualSave() {
  if (autoSaveTimer) {
    clearTimeout(autoSaveTimer)
    autoSaveTimer = null
  }
  await doSave(true)
}

async function doSave(createVersion) {
  if (!editor.value) return
  saving.value = true
  documentStore.setSaveState('saving')
  try {
    const payload = {
      contentJson: JSON.stringify(editor.value.getJSON()),
      expectedVersion: props.document.currentVersion,
      createVersion
    }
    if (createVersion && localTitle.value && localTitle.value !== props.document.title) {
      payload.title = localTitle.value
    }
    const res = await saveDocumentContent(props.document.id, payload)
    dirty.value = false
    appliedVersion = res.data.currentVersion
    documentStore.applySavedDocument(res.data)
    documentStore.setSaveState('saved')
    if (createVersion) {
      ElMessage.success(res.msg || '保存成功，已创建新版本')
      emit('saved', res.data)
    }
  } catch (err) {
    // 业务失败时 request 拦截器已弹出错误提示，这里只更新状态栏与冲突处理
    const msg = err?.message || '保存失败'
    documentStore.setSaveState('error', msg)
    if (msg.includes('其他窗口') || msg.includes('版本')) {
      // 并发冲突（验收 21.3.6/21.3.7）：提示刷新恢复最新内容
      try {
        await ElMessageBox.confirm(
          `${msg}。是否加载服务器上的最新内容？（未保存的本地修改将丢失）`,
          '版本冲突',
          { confirmButtonText: '加载最新内容', cancelButtonText: '暂不', type: 'warning' }
        )
        const res = await getDocument(props.document.id)
        editor.value.commands.setContent(parseContent(res.data.contentJson))
        localTitle.value = res.data.title
        documentStore.applySavedDocument(res.data)
        dirty.value = false
        documentStore.setSaveState('saved')
      } catch {
        // 用户取消，保持 dirty 状态可继续手动处理
      }
    }
  } finally {
    saving.value = false
  }
}

function onTitleChange() {
  // 标题修改视为脏数据，随下次手动保存提交
  if (localTitle.value !== props.document.title) {
    dirty.value = true
  }
}

// ========== 确认文书 ==========

async function onConfirm() {
  // 确认前先落盘未保存修改
  if (dirty.value) {
    await doSave(true)
  }
  confirming.value = true
  try {
    const res = await confirmDocument(props.document.id)
    appliedVersion = res.data.currentVersion
    documentStore.applySavedDocument(res.data)
    ElMessage.success('文书已确认')
    emit('confirmed', res.data)
  } catch {
    // 拦截器已提示错误
  } finally {
    confirming.value = false
  }
}

// ========== 保存状态文案与生命周期 ==========

const saveStateText = computed(() => {
  switch (documentStore.saveState) {
    case 'saving':
      return '保存中…'
    case 'saved':
      return '已自动保存'
    case 'error':
      return documentStore.saveErrorMessage || '保存失败'
    default:
      return dirty.value ? '有未保存修改' : ''
  }
})

/** 有未保存修改时拦截页面刷新/关闭（验收 21.3.8） */
function onBeforeUnload(e) {
  if (dirty.value) {
    e.preventDefault()
    e.returnValue = ''
  }
}

onMounted(() => {
  window.addEventListener('beforeunload', onBeforeUnload)
  refreshEditorState()
})

onBeforeUnmount(() => {
  window.removeEventListener('beforeunload', onBeforeUnload)
  if (autoSaveTimer) clearTimeout(autoSaveTimer)
  editor.value?.destroy()
})

// 切换文书时重置编辑器内容
watch(
  () => props.document.id,
  () => {
    appliedVersion = props.document.currentVersion
    localTitle.value = props.document.title || ''
    editor.value?.commands.setContent(parseContent(props.document.contentJson))
    dirty.value = false
    documentStore.resetSaveState()
  }
)

// 外部版本变更（AI 修改/版本恢复）时自动重载内容（V3.0 阶段六）
watch(
  () => props.document.currentVersion,
  (nv) => {
    if (nv !== appliedVersion && props.document.contentJson) {
      appliedVersion = nv
      editor.value?.commands.setContent(parseContent(props.document.contentJson))
      localTitle.value = props.document.title || ''
      dirty.value = false
      documentStore.resetSaveState()
    }
  }
)

// ===== 版本历史 =====

async function openVersionPanel() {
  versionVisible.value = true
  versionLoading.value = true
  try {
    const res = await listDocumentVersions(props.document.id)
    versions.value = res.data || []
  } catch {
    // 拦截器已提示
  } finally {
    versionLoading.value = false
  }
}

async function onRestore(row) {
  try {
    await ElMessageBox.confirm(
      `确定恢复至 v${row.versionNo}？（将创建新版本 v${props.document.currentVersion + 1}，历史版本保留）`,
      '版本恢复',
      { confirmButtonText: '恢复', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  try {
    const res = await restoreDocumentVersion(props.document.id, row.versionNo)
    documentStore.applySavedDocument(res.data)
    ElMessage.success(`已恢复至 v${row.versionNo}（当前 v${res.data.currentVersion}）`)
  } catch {
    // 拦截器已提示
  }
}

/** 供父组件在离开 DOCUMENT 模式前检查未保存修改 */
defineExpose({
  hasUnsavedChanges: () => dirty.value,
  saveNow: manualSave
})
</script>

<style scoped>
.document-editor {
  display: flex;
  flex-direction: column;
  height: 100%;
  background: var(--el-bg-color);
}

.editor-toolbar {
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 8px 12px;
  border-bottom: 1px solid var(--el-border-color-lighter);
  flex-shrink: 0;
  flex-wrap: wrap;
}

.title-input {
  width: 220px;
}

.title-input :deep(.el-input__inner) {
  font-weight: 600;
}

.toolbar-divider {
  width: 1px;
  height: 18px;
  background: var(--el-border-color);
  margin: 0 6px;
}

.toolbar-spacer {
  flex: 1;
}

.tool-btn {
  border: none;
  background: transparent;
  padding: 4px 8px;
  border-radius: 4px;
  cursor: pointer;
  font-size: 12px;
  color: var(--el-text-color-regular);
  display: inline-flex;
  align-items: center;
  line-height: 1.4;
}

.tool-btn:hover:not(:disabled) {
  background: var(--el-fill-color-light);
}

.tool-btn.active {
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
}

.tool-btn:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}

.toolbar-right {
  display: flex;
  align-items: center;
  gap: 8px;
}

.save-state {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.save-state.saved {
  color: var(--el-color-success);
}

.save-state.error {
  color: var(--el-color-danger);
}

.rotating {
  animation: rotate 1s linear infinite;
}

@keyframes rotate {
  from {
    transform: rotate(0deg);
  }
  to {
    transform: rotate(360deg);
  }
}

.editor-body {
  flex: 1;
  overflow-y: auto;
  padding: 24px 32px;
}

.editor-content {
  max-width: 760px;
  margin: 0 auto;
}

/* Tiptap 正文排版 */
.editor-content :deep(.tiptap-prose) {
  outline: none;
  font-size: 14px;
  line-height: 1.8;
  color: var(--el-text-color-primary);
}

.editor-content :deep(.tiptap-prose h1) {
  font-size: 20px;
  font-weight: 700;
  margin: 18px 0 12px;
  text-align: center;
}

.editor-content :deep(.tiptap-prose h2) {
  font-size: 16px;
  font-weight: 600;
  margin: 16px 0 10px;
}

.editor-content :deep(.tiptap-prose h3) {
  font-size: 14px;
  font-weight: 600;
  margin: 14px 0 8px;
}

.editor-content :deep(.tiptap-prose p) {
  margin: 8px 0;
  text-indent: 2em;
}

.editor-content :deep(.tiptap-prose ul),
.editor-content :deep(.tiptap-prose ol) {
  padding-left: 1.6em;
  margin: 8px 0;
}

.editor-content :deep(.tiptap-prose li) {
  margin: 4px 0;
}

.editor-content :deep(.tiptap-prose p:first-child) {
  text-indent: 0;
}
</style>
