<template>
  <div class="avatar-uploader">
    <el-upload
      class="avatar-upload"
      :show-file-list="false"
      :before-upload="beforeUpload"
      :http-request="handleUpload"
      accept="image/jpeg,image/png,image/gif,image/webp"
    >
      <div class="upload-area" :class="{ 'has-avatar': displayUrl }">
        <img v-if="displayUrl" :src="displayUrl" class="preview-img" />
        <div v-else class="upload-placeholder">
          <el-icon class="upload-icon"><Plus /></el-icon>
          <span class="upload-text">上传头像</span>
        </div>
        <div class="upload-overlay">
          <el-icon><Camera /></el-icon>
          <span>更换头像</span>
        </div>
      </div>
    </el-upload>
  </div>
</template>

<script setup>
import { ref, computed } from 'vue'
import { uploadAvatar } from '@/api/user'
import { ElMessage } from 'element-plus'
import { resolveUrl } from '@/utils/server'

/**
 * 组件属性
 * @prop {string} currentUrl 当前已保存的头像地址（后端返回的相对路径）
 * @prop {boolean} deferUpload 延迟上传模式：仅预览不回传，把文件交给父组件统一处理
 */
const props = defineProps({
  currentUrl: { type: String, default: '' },
  deferUpload: { type: Boolean, default: false }
})

/** 头像选择完成后触发，payload 为头像地址（延迟模式下附带原始文件对象） */
const emit = defineEmits(['uploaded'])

// 本地预览地址（选择新头像后优先展示，未选择时才显示既有头像）
const localPreview = ref('')

// 后端返回的 currentUrl 是相对路径，需要解析为可访问地址
const displayUrl = computed(() => localPreview.value || resolveUrl(props.currentUrl))

/**
 * 上传前的文件校验：仅允许指定图片格式，且大小不超过 5MB
 * @param {File} file 待上传的文件
 * @returns {boolean} true 通过校验，false 阻止上传并提示错误
 */
function beforeUpload(file) {
  const isImage = ['image/jpeg', 'image/png', 'image/gif', 'image/webp'].includes(file.type)
  if (!isImage) {
    ElMessage.error('仅支持 JPG、PNG、GIF、WebP 格式')
    return false
  }
  if (file.size > 5 * 1024 * 1024) {
    ElMessage.error('图片大小不能超过 5MB')
    return false
  }
  return true
}

/**
 * 头像上传处理入口（覆盖 el-upload 默认请求行为）
 * @param {Object} opt - 上传参数对象
 * @param {File} opt.file 待上传的文件
 */
async function handleUpload({ file }) {
  // 延迟上传模式：只预览，不上传，把文件传给父组件（用于注册页先注册后传头像）
  if (props.deferUpload) {
    localPreview.value = URL.createObjectURL(file)
    emit('uploaded', localPreview.value, file)
    return
  }
  // 立即上传模式：调用后端接口上传并回调返回的头像地址
  try {
    const res = await uploadAvatar(file)
    ElMessage.success('头像上传成功')
    emit('uploaded', res.avatarUrl)
  } catch (e) { /* handled by interceptor */ }
}
</script>

<style scoped>
.avatar-uploader {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
}

.upload-area {
  width: 120px;
  height: 120px;
  border-radius: 50%;
  border: 2px dashed var(--border-secondary, var(--tint-10));
  cursor: pointer;
  overflow: hidden;
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: all 0.3s ease;
}

.upload-area:hover {
  border-color: var(--accent-blue, #4f8eff);
}

.upload-area.has-avatar {
  border-style: solid;
  border-color: transparent;
}

.preview-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.upload-placeholder {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  color: var(--text-secondary, #8b8b9e);
}

.upload-icon {
  font-size: 28px;
}

.upload-text {
  font-size: 12px;
}

.upload-overlay {
  position: absolute;
  inset: 0;
  border-radius: 50%;
  background: rgba(0, 0, 0, 0.55);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4px;
  color: #fff;
  font-size: 12px;
  opacity: 0;
  transition: opacity 0.2s ease;
}

.upload-area:hover .upload-overlay {
  opacity: 1;
}

.upload-overlay .el-icon {
  font-size: 22px;
}
</style>