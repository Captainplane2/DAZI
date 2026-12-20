<script setup>
import { onMounted, ref } from 'vue'
import { addSensitiveWord, deleteSensitiveWord, listSensitiveWords } from '@/api/sensitiveWords'

const words = ref([])
const total = ref(0)
const page = ref(1)
const size = 20
const input = ref('')
const busy = ref(false)
const feedback = ref(null)

async function load(targetPage = page.value) {
  busy.value = true
  page.value = targetPage
  try {
    const res = await listSensitiveWords({ page: page.value, size }, { silent: true })
    words.value = res?.records || []
    total.value = res?.total || 0
  } catch (e) {
    feedback.value = { type: 'error', text: `${e.message}（code=${e.code}）` }
  } finally {
    busy.value = false
  }
}

async function onAdd() {
  const word = input.value.trim()
  if (!word || word.length > 50) {
    feedback.value = { type: 'error', text: '敏感词须为 1～50 个字符' }
    return
  }
  busy.value = true
  feedback.value = null
  try {
    await addSensitiveWord(word, { silent: true })
    input.value = ''
    feedback.value = { type: 'ok', text: `已添加敏感词「${word}」，DFA 过滤树已热刷新生效` }
    await load(1)
  } catch (e) {
    feedback.value = { type: 'error', text: `${e.message}（code=${e.code}）` }
  } finally {
    busy.value = false
  }
}

async function onDelete(item) {
  busy.value = true
  feedback.value = null
  try {
    await deleteSensitiveWord(item.id, { silent: true })
    feedback.value = { type: 'ok', text: `已删除敏感词「${item.word}」` }
    await load(page.value)
  } catch (e) {
    feedback.value = { type: 'error', text: `${e.message}（code=${e.code}）` }
  } finally {
    busy.value = false
  }
}

onMounted(() => load(1))
</script>

<template>
  <div class="words-panel">
    <h3 class="panel-title">敏感词库管理（共 {{ total }} 条）</h3>
    <p class="panel-desc">增删敏感词后服务端内存 DFA 树即时热刷新，发局、聊天、评价、举报与社区动态命中均将返回 40002 拦截。</p>

    <form class="add-row" @submit.prevent="onAdd">
      <input v-model="input" class="word-input" maxlength="50" placeholder="输入新增敏感词" data-testid="word-input" />
      <button type="submit" class="btn btn-primary" :disabled="busy" data-testid="add-word">新增并生效</button>
    </form>

    <p v-if="feedback" class="feedback" :class="`is-${feedback.type}`" data-testid="word-feedback">{{ feedback.text }}</p>

    <div v-if="words.length === 0" class="empty">暂无敏感词</div>
    <ul v-else class="word-tags" data-testid="word-list">
      <li v-for="item in words" :key="item.id" class="word-tag">
        <span>{{ item.word }}</span>
        <button type="button" class="remove-btn" :disabled="busy" :data-delete-word="item.id" @click="onDelete(item)">×</button>
      </li>
    </ul>

    <div v-if="total > size" class="pager">
      <button type="button" class="btn" :disabled="page <= 1 || busy" @click="load(page - 1)">上一页</button>
      <span>第 {{ page }} / {{ Math.ceil(total / size) }} 页</span>
      <button type="button" class="btn" :disabled="page * size >= total || busy" @click="load(page + 1)">下一页</button>
    </div>
  </div>
</template>

<style scoped>
.words-panel {
  padding: 20px;
  background: #fff;
  border-radius: 12px;
  box-shadow: 0 2px 10px rgba(31, 31, 36, 0.04);
}

.panel-title {
  margin: 0 0 6px;
  font-size: 16px;
  color: #1f1f24;
}

.panel-desc {
  margin: 0 0 16px;
  font-size: 13px;
  color: #969799;
}

.add-row {
  display: flex;
  gap: 10px;
  margin-bottom: 14px;
}

.word-input {
  width: 260px;
  height: 34px;
  padding: 0 10px;
  border: 1px solid #dcdee0;
  border-radius: 6px;
  font-size: 14px;
}

.btn {
  height: 34px;
  padding: 0 16px;
  border: 1px solid #dcdee0;
  border-radius: 6px;
  background: #fff;
  font-size: 13px;
  cursor: pointer;
}

.btn-primary {
  border-color: var(--dz-primary);
  background: var(--dz-primary);
  color: #fff;
}

.btn:disabled {
  opacity: 0.5;
  cursor: default;
}

.feedback {
  margin: 0 0 14px;
  font-size: 13px;
}

.feedback.is-ok {
  color: #078344;
}

.feedback.is-error {
  color: #cf1322;
}

.word-tags {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.word-tag {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 10px;
  border-radius: 999px;
  background: #f7f8fa;
  border: 1px solid #ebedf0;
  font-size: 13px;
  color: #323233;
}

.remove-btn {
  border: none;
  background: transparent;
  color: #969799;
  font-size: 16px;
  line-height: 1;
  cursor: pointer;
}

.remove-btn:hover {
  color: #ee0a24;
}

.empty {
  padding: 28px 0;
  color: #969799;
  font-size: 13px;
}

.pager {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 12px;
  margin-top: 16px;
  font-size: 13px;
}
</style>
