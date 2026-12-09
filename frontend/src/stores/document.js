import { getDocument } from '@/api/document'

/**
 * 文书工作台状态（V3.0 动态智能工作台）
 *
 * mode 三种布局模式（需求第 14 章）：
 * - CHAT：单栏咨询布局（默认）
 * - DOCUMENT：左右分栏（左侧聊天 + 右侧 Tiptap 编辑器）
 * - DOCUMENT_PREVIEW：独立展示文书
 *
 * currentDocument 为当前打开的文书（DocumentVO），编辑器与聊天面板共享；
 * saveState 供编辑器与页面状态栏共同消费。
 */
export const useDocumentStore = defineStore('document', () => {
  const mode = ref('CHAT')
  const currentDocument = ref(null)
  const loading = ref(false)
  // idle | saving | saved | error
  const saveState = ref('idle')
  const lastSavedAt = ref(null)
  const saveErrorMessage = ref('')

  /** 打开文书进入编辑模式（拉取详情回显） */
  async function openEditor(documentId) {
    loading.value = true
    try {
      const res = await getDocument(documentId)
      currentDocument.value = res.data
      mode.value = 'DOCUMENT'
      resetSaveState()
      return res.data
    } finally {
      loading.value = false
    }
  }

  /** 打开文书预览模式（独立展示） */
  async function openPreview(documentId) {
    loading.value = true
    try {
      const res = await getDocument(documentId)
      currentDocument.value = res.data
      mode.value = 'DOCUMENT_PREVIEW'
      return res.data
    } finally {
      loading.value = false
    }
  }

  /** 返回普通咨询布局（保留已保存文书，不丢失） */
  function backToChat() {
    mode.value = 'CHAT'
    resetSaveState()
  }

  /** 关闭编辑器并清空当前文书 */
  function closeEditor() {
    currentDocument.value = null
    mode.value = 'CHAT'
    resetSaveState()
  }

  /** 保存成功后同步最新版本（expectedVersion 并发控制的基准） */
  function applySavedDocument(vo) {
    if (vo && currentDocument.value && vo.id === currentDocument.value.id) {
      currentDocument.value = vo
    }
  }

  function setSaveState(state, errorMessage = '') {
    saveState.value = state
    saveErrorMessage.value = errorMessage
    if (state === 'saved') {
      lastSavedAt.value = new Date()
    }
  }

  function resetSaveState() {
    saveState.value = 'idle'
    saveErrorMessage.value = ''
    lastSavedAt.value = null
  }

  return {
    mode,
    currentDocument,
    loading,
    saveState,
    lastSavedAt,
    saveErrorMessage,
    openEditor,
    openPreview,
    backToChat,
    closeEditor,
    applySavedDocument,
    setSaveState,
    resetSaveState
  }
})
