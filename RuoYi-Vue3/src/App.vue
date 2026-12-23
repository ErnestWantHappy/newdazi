<template>
  <router-view />
  <TeacherMobile auto />
</template>

<script setup>
import useSettingsStore from '@/store/modules/settings'
import TeacherMobile from '@/components/TeacherMobile.vue'
import { handleThemeStyle } from '@/utils/theme'

onMounted(() => {
  nextTick(() => {
    // 初始化主题样式
    handleThemeStyle(useSettingsStore().theme)
  })
})
</script>
