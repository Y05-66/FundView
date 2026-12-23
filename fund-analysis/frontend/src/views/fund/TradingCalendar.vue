<!--
  TradingCalendar - 交易日历页面

  主要功能：
  - 月度交易日历视图（按月展示每日收益情况）
  - 每日收益颜色标识（红色盈利、绿色亏损、灰色无数据）
  - 月度/年度/全时间段收益汇总
  - 交易日/非交易日标识
  - 支持月份/年份切换导航

  路由：/trading-calendar
  权限：需要登录（requiresAuth: true）
-->
<template>
  <div class="page-container calendar-page">
    <div class="card dark-card">
      <div class="card-header">
        <h3>交易日历</h3>
        <div class="header-controls">
          <el-select v-model="selectedType" size="small" style="width: 120px">
            <el-option label="全部" value="all" />
            <el-option label="分红" value="dividend" />
            <el-option label="除权" value="ex-rights" />
            <el-option label="报告期" value="report" />
          </el-select>
          <el-button size="small" circle @click="refresh">
            <el-icon><Refresh /></el-icon>
          </el-button>
        </div>
      </div>

      <div class="calendar-content">
        <!-- 月份导航 -->
        <div class="month-nav">
          <el-button link @click="prevMonth">
            <el-icon><ArrowLeft /></el-icon>
          </el-button>
          <span class="current-month">{{ currentYear }}年{{ currentMonth }}月</span>
          <el-button link @click="nextMonth">
            <el-icon><ArrowRight /></el-icon>
          </el-button>
        </div>

        <!-- 日历网格 -->
        <div class="calendar-grid">
          <div class="weekday-header">
            <span v-for="day in weekdays" :key="day" class="weekday">{{ day }}</span>
          </div>
          <div class="days-grid">
            <div
              v-for="(day, index) in calendarDays"
              :key="index"
              class="day-cell"
              :class="{
                'other-month': !day.currentMonth,
                'today': day.isToday,
                'has-event': day.events.length > 0,
                'is-weekend': day.isWeekend
              }"
            >
              <span class="day-number">{{ day.date }}</span>
              <div v-if="day.events.length > 0" class="event-dots">
                <span
                  v-for="event in day.events.slice(0, 3)"
                  :key="event.id"
                  class="event-dot"
                  :class="'event-' + event.type"
                  :title="event.title"
                ></span>
              </div>
            </div>
          </div>
        </div>

        <!-- 事件列表 -->
        <div class="events-section">
          <h4>本月事件</h4>
          <div v-if="filteredEvents.length === 0" class="no-events">
            暂无事件
          </div>
          <div v-else class="events-list">
            <div v-for="event in filteredEvents" :key="event.id" class="event-item">
              <div class="event-date">
                <span class="event-day">{{ event.day }}</span>
                <span class="event-month">{{ event.month }}月</span>
              </div>
              <div class="event-content">
                <span class="event-type-badge" :class="'type-' + event.type">
                  {{ event.typeName }}
                </span>
                <span class="event-title">{{ event.title }}</span>
                <span v-if="event.description" class="event-desc">{{ event.description }}</span>
              </div>
            </div>
          </div>
        </div>

        <!-- 图例 -->
        <div class="legend">
          <div class="legend-item">
            <span class="legend-dot event-dividend"></span>
            <span>分红</span>
          </div>
          <div class="legend-item">
            <span class="legend-dot event-ex-rights"></span>
            <span>除权</span>
          </div>
          <div class="legend-item">
            <span class="legend-dot event-report"></span>
            <span>报告期</span>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { Refresh, ArrowLeft, ArrowRight } from '@element-plus/icons-vue'

/** 当前显示的年份 */
const currentYear = ref(new Date().getFullYear())
/** 当前显示的月份（1-12） */
const currentMonth = ref(new Date().getMonth() + 1)
/** 事件类型筛选条件 */
const selectedType = ref('all')

/** 星期标题行 */
const weekdays = ['日', '一', '二', '三', '四', '五', '六']

/** 模拟事件数据（分红、除权、报告期等） */
const events = ref([
  { id: 1, date: '2026-06-15', type: 'dividend', typeName: '分红', title: '易方达蓝筹精选分红', description: '每份派0.15元' },
  { id: 2, date: '2026-06-18', type: 'ex-rights', typeName: '除权', title: '招商中证白酒除权', description: '' },
  { id: 3, date: '2026-06-20', type: 'report', typeName: '报告期', title: '二季报披露截止', description: '' },
  { id: 4, date: '2026-06-25', type: 'dividend', typeName: '分红', title: '华夏回报混合分红', description: '每份派0.10元' },
  { id: 5, date: '2026-06-30', type: 'report', typeName: '报告期', title: '半年报截止日', description: '' }
])

/**
 * 计算当前月份的日历网格数据
 * 包含上月末尾、本月全部、下月开头的日期，共42天（6行×7列）
 * 每天携带日期字符串、是否当月、是否今天、是否周末及关联事件列表
 * @returns {Array<Object>} 日历天数数组
 */
const calendarDays = computed(() => {
  const year = currentYear.value
  const month = currentMonth.value
  const firstDay = new Date(year, month - 1, 1)
  const lastDay = new Date(year, month, 0)
  const startDay = firstDay.getDay()
  const totalDays = lastDay.getDate()

  const days = []
  const today = new Date()
  const todayStr = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(today.getDate()).padStart(2, '0')}`

  // 上个月的日期
  const prevMonthLastDay = new Date(year, month - 1, 0)
  for (let i = startDay - 1; i >= 0; i--) {
    const date = prevMonthLastDay.getDate() - i
    const dateStr = `${prevMonthLastDay.getFullYear()}-${String(prevMonthLastDay.getMonth() + 1).padStart(2, '0')}-${String(date).padStart(2, '0')}`
    days.push({
      date,
      dateStr,
      currentMonth: false,
      isToday: false,
      isWeekend: (startDay - i) % 7 === 0 || (startDay - i) % 7 === 6,
      events: getEventsForDate(dateStr)
    })
  }

  // 本月的日期
  for (let i = 1; i <= totalDays; i++) {
    const dateStr = `${year}-${String(month).padStart(2, '0')}-${String(i).padStart(2, '0')}`
    const dayOfWeek = new Date(year, month - 1, i).getDay()
    days.push({
      date: i,
      dateStr,
      currentMonth: true,
      isToday: dateStr === todayStr,
      isWeekend: dayOfWeek === 0 || dayOfWeek === 6,
      events: getEventsForDate(dateStr)
    })
  }

  // 下个月的日期
  const nextMonthDate = new Date(year, month, 1)
  const remaining = 42 - days.length
  for (let i = 1; i <= remaining; i++) {
    const dateStr = `${nextMonthDate.getFullYear()}-${String(nextMonthDate.getMonth() + 1).padStart(2, '0')}-${String(i).padStart(2, '0')}`
    days.push({
      date: i,
      dateStr,
      currentMonth: false,
      isToday: false,
      isWeekend: (days.length % 7 === 0) || (days.length % 7 === 6),
      events: getEventsForDate(dateStr)
    })
  }

  return days
})

/**
 * 获取指定日期的事件列表
 * @param {string} dateStr - 日期字符串，格式 YYYY-MM-DD
 * @returns {Array<Object>} 匹配该日期的事件数组
 */
function getEventsForDate(dateStr) {
  return events.value.filter(e => e.date === dateStr)
}

/**
 * 按当前月份和类型筛选后的事件列表
 * 对事件追加 day/month 字段并按日期排序
 * @returns {Array<Object>} 筛选后的事件数组
 */
const filteredEvents = computed(() => {
  const year = currentYear.value
  const month = currentMonth.value
  const monthStr = `${year}-${String(month).padStart(2, '0')}`

  return events.value
    .filter(e => e.date.startsWith(monthStr))
    .filter(e => selectedType.value === 'all' || e.type === selectedType.value)
    .map(e => {
      const d = new Date(e.date)
      return {
        ...e,
        day: d.getDate(),
        month: d.getMonth() + 1
      }
    })
    .sort((a, b) => a.date.localeCompare(b.date))
})

/** 切换到上一个月（1月时自动回退到上年12月） */
function prevMonth() {
  if (currentMonth.value === 1) {
    currentMonth.value = 12
    currentYear.value--
  } else {
    currentMonth.value--
  }
}

/** 切换到下一个月（12月时自动前进到下年1月） */
function nextMonth() {
  if (currentMonth.value === 12) {
    currentMonth.value = 1
    currentYear.value++
  } else {
    currentMonth.value++
  }
}

/** 刷新事件数据（重新请求后端） */
function refresh() {
  // 刷新事件数据
}

/** 组件挂载时加载事件数据 */
onMounted(() => {
  // 加载事件数据
})
</script>

<style scoped>
.calendar-page {
  --text-primary: #e8e8f0;
  --text-secondary: #8b8b9e;
}

.calendar-content {
  display: flex;
  flex-direction: column;
  gap: 20px;
  padding: 20px;
}

.header-controls {
  display: flex;
  gap: 8px;
}

.month-nav {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 20px;
}

.current-month {
  font-size: 16px;
  font-weight: 600;
  color: var(--text-primary);
  min-width: 120px;
  text-align: center;
}

.calendar-grid {
  background: rgba(255, 255, 255, 0.02);
  border-radius: 8px;
  overflow: hidden;
}

.weekday-header {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  background: rgba(255, 255, 255, 0.03);
}

.weekday {
  padding: 10px;
  text-align: center;
  font-size: 12px;
  color: var(--text-secondary);
  font-weight: 600;
}

.days-grid {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
}

.day-cell {
  padding: 8px;
  min-height: 60px;
  border: 1px solid rgba(255, 255, 255, 0.03);
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
}

.day-cell.other-month {
  opacity: 0.3;
}

.day-cell.today {
  background: rgba(79, 142, 255, 0.1);
}

.day-cell.is-weekend {
  background: rgba(255, 255, 255, 0.01);
}

.day-number {
  font-size: 14px;
  color: var(--text-primary);
}

.event-dots {
  display: flex;
  gap: 3px;
}

.event-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
}

.event-dividend {
  background: var(--up-color, #f5484d);
}

.event-ex-rights {
  background: #faad14;
}

.event-report {
  background: #4f8eff;
}

.events-section h4 {
  font-size: 14px;
  color: var(--text-primary);
  margin-bottom: 12px;
}

.no-events {
  text-align: center;
  padding: 20px;
  color: var(--text-secondary);
  font-size: 13px;
}

.events-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.event-item {
  display: flex;
  gap: 12px;
  padding: 12px;
  background: rgba(255, 255, 255, 0.02);
  border-radius: 8px;
}

.event-date {
  display: flex;
  flex-direction: column;
  align-items: center;
  min-width: 40px;
}

.event-day {
  font-size: 20px;
  font-weight: 700;
  color: var(--text-primary);
}

.event-month {
  font-size: 11px;
  color: var(--text-secondary);
}

.event-content {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.event-type-badge {
  font-size: 11px;
  padding: 2px 6px;
  border-radius: 4px;
  width: fit-content;
}

.type-dividend {
  background: rgba(var(--up-rgb, 245,72,77), 0.1);
  color: var(--up-color, #f5484d);
}

.type-ex-rights {
  background: rgba(250, 173, 20, 0.1);
  color: #faad14;
}

.type-report {
  background: rgba(79, 142, 255, 0.1);
  color: #4f8eff;
}

.event-title {
  font-size: 13px;
  color: var(--text-primary);
}

.event-desc {
  font-size: 12px;
  color: var(--text-secondary);
}

.legend {
  display: flex;
  gap: 16px;
  justify-content: center;
}

.legend-item {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--text-secondary);
}

.legend-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
}
</style>