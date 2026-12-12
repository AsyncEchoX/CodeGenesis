<template>
  <div class="user-info">
    <span class="user-avatar" :style="avatarStyle">
      <img v-if="user?.userAvatar" :src="user.userAvatar" alt="avatar" />
      <span v-else>{{ initial }}</span>
    </span>
    <span v-if="showName" class="user-name">{{ user?.userName || '未知用户' }}</span>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'

interface Props {
  user?: API.UserVO
  size?: number
  showName?: boolean
}

const props = withDefaults(defineProps<Props>(), {
  size: 28,
  showName: true,
})

const initial = computed(() => {
  const name = props.user?.userName || props.user?.userAccount || 'U'
  return name.charAt(0).toUpperCase()
})

const avatarStyle = computed(() => ({
  width: `${props.size}px`,
  height: `${props.size}px`,
  fontSize: `${Math.max(11, Math.round(props.size * 0.42))}px`,
}))
</script>

<style scoped>
.user-info {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.user-avatar {
  flex-shrink: 0;
  border-radius: 50%;
  overflow: hidden;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, #6366f1, #a855f7);
  color: #fff;
  font-weight: 700;
}

.user-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.user-name {
  font-size: 13px;
  color: var(--cg-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
