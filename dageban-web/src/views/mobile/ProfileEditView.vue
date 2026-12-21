<script setup>
import { computed, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showSuccessToast } from 'vant'
import 'vant/es/toast/style'
import { useAuthStore } from '@/stores/auth'
import UserAvatar from '@/components/UserAvatar.vue'
import TagSelector from '@/components/TagSelector.vue'

const router = useRouter()
const auth = useAuthStore()

const form = reactive({
  nickname: auth.profile?.nickname ?? '',
  avatar: auth.profile?.avatar ?? '',
  presetTags: [...(auth.profile?.presetTags || [])],
  customTags: [...(auth.profile?.customTags || [])]
})
const saving = ref(false)
const previewName = computed(() => form.nickname || auth.profile?.nickname || '')

const rules = {
  nickname: [
    { validator: (value) => value.trim().length > 0, message: '昵称不能为空' },
    { validator: (value) => value.trim().length <= 30, message: '昵称最多 30 个字符' }
  ],
  avatar: [
    { validator: (value) => !value.trim() || value.trim().length <= 255, message: '头像地址最多 255 个字符' },
    { validator: (value) => !value.trim() || /^(https:\/\/|http:\/\/|\/uploads\/)/.test(value.trim()), message: '请填写 http(s) 链接或 /uploads/ 开头的站内图片' }
  ]
}

async function onSubmit() {
  saving.value = true
  try {
    await auth.saveProfile({
      nickname: form.nickname.trim(),
      avatar: form.avatar.trim(),
      presetTags: [...form.presetTags],
      customTags: [...form.customTags]
    })
    showSuccessToast('资料已更新')
    router.replace({ name: 'me' })
  } catch {
    // 由全局处理器提示
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <div class="edit">
    <div class="edit-preview">
      <UserAvatar :src="form.avatar.trim()" :name="previewName" :size="72" />
    </div>
    <van-form @submit="onSubmit">
      <van-cell-group inset>
        <van-field
          v-model="form.nickname"
          name="nickname"
          label="昵称"
          maxlength="30"
          show-word-limit
          placeholder="给自己起个名字"
          :rules="rules.nickname"
        />
        <van-field
          v-model="form.avatar"
          name="avatar"
          label="头像地址"
          type="textarea"
          rows="2"
          autosize
          placeholder="可选；填写 http(s) 或 /uploads/ 开头的站内图片"
          :rules="rules.avatar"
        />
      </van-cell-group>

      <div class="edit-tags">
        <TagSelector
          v-model:preset-tags="form.presetTags"
          v-model:custom-tags="form.customTags"
          title="我的兴趣与习惯标签"
        />
      </div>

      <div class="edit-actions">
        <van-button round block type="primary" native-type="submit" :loading="saving">保存</van-button>
      </div>
    </van-form>
  </div>
</template>

<style scoped>
.edit-preview {
  display: grid;
  place-items: center;
  padding: 16px 0 20px;
}

.edit :deep(.van-cell-group--inset) {
  margin: 0;
}

.edit-tags {
  margin-top: 12px;
}

.edit-actions {
  margin-top: 20px;
  padding-bottom: 16px;
}
</style>
