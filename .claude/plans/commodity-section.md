# Plan: 新增商品行情板块（黄金、白银、石油等）

## Context

用户希望在基金分析系统中新增一个查看黄金、白银、石油等大宗商品行情的板块。当前系统只有股票指数行情，没有商品数据。

## 实现方案

### 1. 后端：在 `fetchMarketIndices()` 中添加商品 secids

**File:** `TiantianFundDataSourceAdapter.java` (line 825)

在现有的 `secids` 参数中追加商品期货代码：

| secid | 名称 |
|---|---|
| `113.AU0` | 沪金主力（黄金） |
| `113.AG0` | 沪银主力（白银） |
| `113.SC0` | 原油主力（石油） |
| `113.CU0` | 沪铜主力（铜） |
| `113.AL0` | 沪铝主力（铝） |
| `113.NI0` | 沪镍主力（镍） |
| `113.ZN0` | 沪锌主力（锌） |
| `113.RB0` | 螺纹钢主力 |
| `113.I0` | 铁矿石主力 |
| `113.M0` | 豆粕主力 |

同时更新 Tencent fallback 的 `secidMap`、`nameMap` 映射。

### 2. 后端：新增商品行情 API 端点

**File:** `MarketController.java`

新增 `GET /api/v1/market/commodities` 端点，从 `fetchMarketIndices()` 中过滤出商品类型的数据返回。

### 3. 前端：新增商品行情页面

**File:** 新建 `frontend/src/views/market/CommodityIndex.vue`

- 显示黄金、白银、石油等商品行情卡片
- 与 `MarketIndex.vue` 类似的布局风格
- 每10秒自动刷新

### 4. 前端：添加路由和导航

**File:** `frontend/src/router/index.js`

添加 `/commodities` 路由。

## Files to modify

1. `fund-analysis/src/main/java/com/fundanalysis/infrastructure/dataprovider/TiantianFundDataSourceAdapter.java` — 添加商品 secids
2. `fund-analysis/src/main/java/com/fundanalysis/api/web/MarketController.java` — 新增商品 API
3. `fund-analysis/frontend/src/views/market/CommodityIndex.vue` — 新建商品页面
4. `fund-analysis/frontend/src/router/index.js` — 添加路由

## Verification

1. 启动后端和前端
2. 访问商品行情页面，确认能看到黄金、白银、石油等数据
3. 确认数据每10秒自动更新
