# Plan: 基金列表默认视图按时段切换

## Context

当前基金列表页面在无搜索/筛选时，默认显示东方财富热门基金（`isHotMode=true`），无论什么时间都一样。用户希望：
- **开盘时间（9:25-19:00）**：显示按今日实时涨幅排序的基金列表（用数据库里的估值数据排序）
- **收盘后/晚上（19:00后）**：显示东方财富热门基金

问题根源：
1. **前端**：`fetchFunds()` 无条件走 `isHotMode` → `getHotFunds(20)`
2. **后端**：`listFunds()` 排序只查 `is_estimate=0`（实际涨幅），交易日开盘时没有实际数据，导致排序用的是昨天的数据

## Changes

### 1. Backend: `FundDataService.java` — 排序逻辑改为交易日用估值数据

**File:** `fund-analysis/src/main/java/com/fundanalysis/application/service/FundDataService.java`

在 `listFunds()` 方法中（第80-100行），修改排序 SQL：

- **交易日**：排序改为查 `is_estimate=1` 的今日估值数据（而非 `is_estimate=0`）
- **非交易日**：保持不变，仍查上一个交易日的 `is_estimate=0` 实际数据

### 2. Frontend: `FundList.vue` — 默认视图按时段切换

**File:** `fund-analysis/frontend/src/views/fund/FundList.vue`

**a)** 添加 `isTradingHours()` 函数（判断当前是否在交易时段 9:25-19:00 的工作日）

**b)** 修改 `fetchFunds()` 函数：
- 交易时段：`isHotMode=false`，调用 `getFundList({sortBy:'daily_return', sortOrder:'desc'})` 显示按涨幅排序的列表
- 非交易时段：保持 `isHotMode=true`，调用 `getHotFunds(20)` 显示热门基金

**c)** 修改表格标题显示：交易时段显示"实时涨幅排行"，非交易时段显示"热门基金"

**d)** 修改 `startAutoRefresh()`：交易时段也要刷新列表数据

## Files to modify

1. `fund-analysis/src/main/java/com/fundanalysis/application/service/FundDataService.java` (lines 80-100)
2. `fund-analysis/frontend/src/views/fund/FundList.vue` (lines 399-418, 468-488, 102)

## Verification

1. 启动后端和前端
2. 在交易时段（9:25-19:00）打开基金列表 → 应显示按今日涨幅排序的基金（带"估"标记）
3. 在非交易时段打开基金列表 → 应显示东方财富热门基金
4. 搜索/筛选功能不受影响
