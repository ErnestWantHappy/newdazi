<template>
  <el-card class="chart-card" shadow="hover" ref="cardRef" :class="{ 'is-fullscreen': isFullscreen }">
    <template #header>
      <div class="card-header">
        <span class="header-title">📊 {{ scoreLabel }}对比（满分 100）</span>
        <div class="chart-actions">
           <el-button 
            :icon="Back" 
            circle 
            v-if="isFullscreen"
            @click="toggleFullscreen"
            title="退出全屏"
          />
          <el-button 
            :icon="FullScreen" 
            circle 
            v-else
            @click="toggleFullscreen"
            title="全屏显示"
          />
        </div>
      </div>
    </template>
    <div ref="chartRef" class="chart-container"></div>
  </el-card>
</template>

<script setup>
import { computed, ref, onMounted, watch, nextTick, onUnmounted } from 'vue';
import * as echarts from 'echarts';
import { FullScreen, Back } from '@element-plus/icons-vue';

const props = defineProps({
  data: {
    type: Array,
    required: true
  },
  multiCourse: Boolean
});

const scoreLabel = computed(() => props.multiCourse ? '班级课均分' : '班级均分');
const chartRef = ref(null);
const cardRef = ref(null);
let chartInstance = null;
const isFullscreen = ref(false);
const originalHeight = '400px';

watch([() => props.data, scoreLabel], () => {
  nextTick(() => renderChart());
});

onMounted(() => {
  nextTick(() => {
    initChart();
    renderChart();
  });
  window.addEventListener('resize', handleResize);
});

onUnmounted(() => {
  window.removeEventListener('resize', handleResize);
  disposeChart();
});

function initChart() {
  if (chartRef.value && !chartInstance) {
    chartInstance = echarts.init(chartRef.value);
  }
}

function handleResize() {
  if (isFullscreen.value && chartRef.value) {
    const headerEl = cardRef.value?.$el?.querySelector('.el-card__header');
    const headerHeight = headerEl ? headerEl.offsetHeight : 60;
    chartRef.value.style.height = (window.innerHeight - headerHeight - 40) + 'px';
  }
  chartInstance && chartInstance.resize();
}

function disposeChart() {
  if (chartInstance) {
    chartInstance.dispose();
    chartInstance = null;
  }
}

function renderChart() {
  if (!chartInstance) initChart();
  if (!chartInstance) return;

  const classMap = new Map();
  props.data.forEach(s => {
    const cls = s.className;
    if (!classMap.has(cls)) {
      classMap.set(cls, { scoreSum: 0, studentCount: 0, lessonCount: 0, pendingLessonCount: 0 });
    }
    const stats = classMap.get(cls);
    stats.scoreSum += s.filteredAverage;
    stats.studentCount++;
    stats.lessonCount += s.validLessonCount;
    stats.pendingLessonCount += s.pendingLessonCount;
  });
  
  const classStats = Array.from(classMap.entries())
    .sort(([a], [b]) => a.localeCompare(b, 'zh-CN', { numeric: true }));
  
  const option = {
    tooltip: {
      trigger: 'axis',
      renderMode: 'richText',
      formatter: ([point]) => {
        if (!point) return '';
        const [, stats] = classStats[point.dataIndex];
        const lines = [
          point.name,
          `${scoreLabel.value}：${point.value.toFixed(1)} 分`,
          `计入人数：${stats.studentCount} 人`,
          `人均有效课次：${(stats.lessonCount / stats.studentCount).toFixed(1)} 节`
        ];
        if (stats.pendingLessonCount > 0) {
          lines.push(`含 ${stats.pendingLessonCount} 条操作待批成绩（按已有分计入）`);
        }
        return lines.join('\n');
      }
    },
    xAxis: {
      type: 'category',
      data: classStats.map(([cls]) => cls + '班'),
      axisLabel: { 
        rotate: 0,
        fontSize: isFullscreen.value ? 16 : 12
      }
    },
    yAxis: { 
      type: 'value', 
      name: '分数',
      min: 0,
      max: 100,
      nameTextStyle: { fontSize: isFullscreen.value ? 16 : 12 }
    },
    series: [{
      type: 'bar',
      data: classStats.map(([, stats]) => Number((stats.scoreSum / stats.studentCount).toFixed(1))),
      itemStyle: {
        color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
          { offset: 0, color: '#409EFF' },
          { offset: 1, color: '#67C23A' }
        ])
      },
      label: { 
        show: true, 
        position: 'top',
        formatter: ({ value }) => value.toFixed(1),
        fontSize: isFullscreen.value ? 14 : 12
      }
    }],
    grid: { 
      left: '10%', 
      right: '10%', 
      bottom: isFullscreen.value ? '10%' : '15%', 
      top: isFullscreen.value ? '10%' : '15%' 
    }
  };
  
  chartInstance.setOption(option, true);
}

function toggleFullscreen() {
    const cardEl = cardRef.value?.$el;
    if (!cardEl) return;
  
    if (!document.fullscreenElement) {
        cardEl.requestFullscreen().then(() => {
            isFullscreen.value = true;
            setTimeout(() => {
                const headerEl = cardEl.querySelector('.el-card__header');
                const headerHeight = headerEl ? headerEl.offsetHeight : 60;
                if (chartRef.value) {
                    chartRef.value.style.height = (window.innerHeight - headerHeight - 40) + 'px';
                }
                renderChart();
                chartInstance && chartInstance.resize();
            }, 300);
        });
    } else {
        document.exitFullscreen().then(() => {
            isFullscreen.value = false;
            if (chartRef.value) {
                chartRef.value.style.height = originalHeight;
            }
            setTimeout(() => {
                renderChart();
                chartInstance && chartInstance.resize();
            }, 100);
        });
    }
}

document.addEventListener('fullscreenchange', () => {
    if (!document.fullscreenElement && isFullscreen.value) {
        isFullscreen.value = false;
        if (chartRef.value) {
            chartRef.value.style.height = originalHeight;
        }
        setTimeout(() => {
            renderChart();
            chartInstance && chartInstance.resize();
        }, 100);
    }
});
</script>

<style scoped>
.chart-container {
  width: 100%;
  height: 400px;
}
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  width: 100%;
}
.header-title {
  flex-shrink: 0;
  font-weight: bold;
}
.chart-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-left: auto;
}

.is-fullscreen {
  position: fixed !important;
  top: 0 !important;
  left: 0 !important;
  width: 100vw !important;
  height: 100vh !important;
  z-index: 9999 !important;
  background-color: #fff !important;
  margin: 0 !important;
  border-radius: 0 !important;
}
</style>
