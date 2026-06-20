# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

Fund Analysis System (基金分析系统) — a Chinese mutual fund analysis platform with a Java 21 / Spring Boot 3.2.5 backend, a Vue 3 SPA frontend, and a WeChat Mini Program frontend. Data is sourced from East Money (东方财富) APIs. Requirements spec: `基金分析系统需求文档_V1.0.md`. Developer docs: `fund-analysis/开发者文档.md` (~32KB of detailed implementation guides for backend, frontend, and miniapp — covers API endpoints, component patterns, utility functions, and miniapp development in depth).

## Build & Run Commands

### Backend (fund-analysis/)
```bash
cd fund-analysis

# Build (use mvnw.cmd on cmd.exe, ./mvnw in git-bash)
mvnw.cmd clean package -DskipTests

# Run
mvnw.cmd spring-boot:run

# Run tests
mvnw.cmd test

# Run single test class
mvnw.cmd test -Dtest=ClassName

# Run single test method
mvnw.cmd test -Dtest=ClassName#methodName
```

### Frontend (fund-analysis/frontend/)
```bash
cd fund-analysis/frontend

# Install dependencies
npm install

# Dev server (port 3000, proxies /api to localhost:8080)
npm run dev

# Production build (outputs to dist/)
npm run build
```

### Convenience Scripts (repo root)
- `start.bat` — starts backend and frontend together
- `start-ngrok.bat` — starts with ngrok tunnel for external access
- `update-miniapp-ip.bat` — updates miniapp server config with current LAN IP
- `auto-sync-miniapp-ip.bat` — non-interactive version of the above (for scheduled tasks)

### Nginx (fund-analysis/nginx/)
Production nginx config with SSL, reverse proxy to backend (port 8080), static frontend serving, and Swagger/Knife4j path forwarding.

### Infrastructure Requirements
- MySQL 8.x — database `fund_analysis`, schema managed by Flyway (`src/main/resources/db/migration/`)
- Redis — dependency present but not actively used; all caching is in-memory via ConcurrentHashMap
- JDK 21 — configured in `.vscode/settings.json` as `D:/jdk/jdk-21`
- Maven — settings at `D:/maven/apache-maven-3.9.12/conf/settings.xml`

### Production Deployment
```bash
# Database
CREATE DATABASE fund_analysis DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

# Backend
cd fund-analysis
mvnw.cmd clean package -DskipTests
java -jar target/fund-analysis.jar --spring.profiles.active=prod

# Frontend
cd fund-analysis/frontend
npm run build
# Deploy dist/ to Nginx
```

## Architecture

### Backend: Hexagonal (Ports & Adapters)

```
com.fundanalysis
├── api/web/           # REST controllers
├── api/dto/           # Request/response DTOs (ApiResponse<T>, PageResult<T>, etc.)
├── api/interceptor/   # JWT auth interceptor
├── application/
│   ├── service/       # Application services
│   └── port/          # Outbound ports (FundDataSourcePort, AiPort, SmsServicePort interfaces)
├── common/
│   └── util/          # Utility classes (TradingDayUtil)
├── domain/
│   ├── model/         # Domain records (immutable Java records)
│   ├── analysis/      # Analysis engine (ReturnCalculator, RiskCalculator, AnalysisEngine)
│   ├── health/        # Health score system (HealthScoreCalculator, HealthDimension)
│   └── ranking/       # Ranking logic
├── infrastructure/
│   ├── persistence/   # MyBatis-Plus entities, mappers, FundEntityConverter
│   ├── dataprovider/  # Data source adapters (TiantianFundDataSourceAdapter)
│   ├── ai/            # AI adapter (DashScopeAdapter — Alibaba Qwen models via OkHttp SSE)
│   └── external/      # External service adapters
└── config/            # Spring config (WebMvcConfig, MyBatisPlusConfig, FundAnalysisProperties)
```

Key architectural patterns:
- **Domain models** are Java `record` types (immutable). **Persistence entities** are Lombok `@Data` classes. `FundEntityConverter` maps between them (handles JSON serialization for `tags` field).
- **Data source port**: `FundDataSourcePort` interface defines outbound data fetching. `TiantianFundDataSourceAdapter` implements it using East Money HTTP APIs (JSONP/HTML scraping). This is the only adapter; the `fund.analysis.data-source.primary` config selects it. Uses Java 21 `HttpClient` with in-memory caching (ConcurrentHashMap-backed, not Spring Cache/Redis). Supports A-share, HK-share (via Tencent API), and US-share (via Tencent API) quotes.
- **AI port**: `AiPort` interface for AI chat. `DashScopeAdapter` implements it using Alibaba DashScope API (Qwen models) with OkHttp SSE. Supports multi-model fallback with health tracking — 3 consecutive failures marks model unavailable, auto-retry after 30 minutes. Automatically switches to backup models on quota/rate-limit errors. `AiController` exposes both SSE streaming (`/api/v1/ai/chat/stream`) and synchronous (`/api/v1/ai/chat`) endpoints. WebSocket support also exists (`WebSocketConfig`, `AiWebSocketHandler`) with Vite proxying `/ws` in dev. A separate `DataUpdateWebSocketHandler` pushes real-time data update notifications (fund list, sector, market index, fund detail changes) to connected frontend clients — used by `DataSchedulerService` after scheduled data fetches.
- **SMS port**: `SmsServicePort` interface exists but has no implementation — a placeholder for future SMS functionality.
- **Purchase confirmation**: `PurchaseConfirmationService` handles buy order confirmation with trading rules (before/after 15:00 cutoff). Supports pending/confirmed/cancelled states, daily auto-confirmation task.
- **Holiday data**: `TradingDayUtil` loads holiday data from `src/main/resources/trading-day-holidays.yml` (2025-2026 Chinese statutory holidays and adjusted workdays). Includes validation at startup to warn when data needs updating. Add new year's data before December each year.
- **Auth**: No Spring Security filter chain. Auth is a custom MVC interceptor (`AuthInterceptor`) using JJWT. Endpoints excluded from auth: `/funds/**`, `/analysis/**`, `/rankings/**`, `/market/**`, `/admin/**`, `/users/watchlist/**`. Only `/users/profile` and other user-specific endpoints require a Bearer token. Only `spring-security-crypto` is used (for password hashing).
- **Unified response**: All API responses use `ApiResponse<T>` with `code`, `message`, `data`, `timestamp`, `traceId`.
- **Pagination**: `PageResult<T>` wraps paginated results.

### Domain Analysis Details

- **AnalysisEngine**: Orchestrates performance and risk analysis using `ReturnCalculator` and `RiskCalculator`
- **Core formulas** (all in `ReturnCalculator` / `RiskCalculator`):
  - 年化收益率: `(1 + totalReturn) ^ (365 / days) - 1`
  - 波动率 (年化): `dailyStdDev * sqrt(252)`
  - 最大回撤: `(peak - trough) / peak`
  - 夏普比率: `(return - riskFreeRate) / volatility` (risk-free rate = 2.5%)
- **HealthScoreCalculator**: 6-dimension weighted scoring system:
  - Return (25%): performance metrics
  - Risk (25%): volatility and drawdown measures
  - Manager (20%): manager tenure and experience
  - Holding (15%): portfolio concentration and quality
  - Scale (10%): fund size appropriateness
  - Fee (5%): expense ratio evaluation
- **FundClassificationService**: Classifies funds by type (股票型, 混合型, 债券型, etc.)
- **SectorClassificationService**: Classifies market sectors for analysis

### Frontend: Vue 3 SPA

```
frontend/src/
├── api/          # Axios API layer (index.js has interceptors, fund.js/user.js/ai.js have endpoints)
├── stores/       # Pinia stores (user.js, background.js)
├── router/       # Vue Router (SPA with MainLayout wrapper)
├── layouts/      # MainLayout.vue (sidebar + content)
├── components/   # Shared components (AiAssistant.vue chat widget, AvatarPicker.vue)
├── utils/        # Utilities (cache.js for sessionStorage caching, tradingDay.js, websocket.js)
└── views/        # Page components organized by feature
    ├── fund/     # FundList, FundDetail, Watchlist, FundScreener, FundCompare,
    │             # StyleDrift, FundDiagnosis, ManagerProfile, ManagerCompare,
    │             # Attribution, PositionPenetration, DCACalculator, TradingCalendar
    ├── analysis/ # HealthScore
    ├── rankings/ # FundRankings, DailyLeaderboard, SectorRankings
    ├── market/   # MarketIndex, CommodityIndex, MarketThermometer
    └── user/     # Login, Register, Profile, Alerts
```

- UI framework: Element Plus. Charts: ECharts.
- State management: Pinia stores in `stores/` — `user.js` (auth state), `background.js` (6 CSS-variable-based dark themes: pure-black, deep-blue, aurora, midnight, dark-green, warm-dark)
- API base: `/api/v1` (proxied to backend in dev, nginx in prod)
- Auth: Token stored in `localStorage`, attached via Axios request interceptor. Router guard (`router.beforeEach`) redirects unauthenticated users to `/login`; public pages (`/login`, `/register`, `/sector-rankings`, `/commodities`) are exempt.
- 401 responses auto-redirect to `/login`
- **GET request caching**: Axios interceptor uses `sessionStorage` via `utils/cache.js` — GET responses are cached and subsequent identical requests return cached data (cancel token prevents duplicate network calls). Cache is keyed by URL + params.
- **Auto-retry**: Failed requests (network errors, 5xx) are retried up to 2 times with a 1s delay between attempts.
- Response interceptor unwraps `ApiResponse.data` automatically
- Path alias: `@` maps to `frontend/src/` (configured in vite.config.js)
- Vite dev server proxies `/api` to `localhost:8080` and `/ws` to `localhost:8080` (WebSocket)
- CSS preprocessor: Sass (used in .vue `<style lang="scss">` blocks)
- Dark-only design: all 6 themes are dark themes implemented via CSS custom properties

**Key frontend features**:
- **Fund list**: Shows unit NAV, daily return with estimate badge, fund type filter
- **Watchlist**: Real-time estimate refresh (5s), profit calendar, buy/sell operations
- **Portfolio**: User-defined fund portfolios with benchmark comparison (e.g., vs 沪深300)
- **Search**: Autocomplete with hot funds (5-min cache), real-time suggestions (300ms debounce)
- **Profit calendar**: Monthly view with daily profit rates, supports month/year/all-time views

### Frontend: WeChat Mini Program (fund-analysis-miniapp/)

A native WeChat Mini Program sharing the same backend API. Built with WXML/WXSS/JS (no framework). Uses ECharts via `ec-canvas` adapter for charts.

- AppID: `wx3456be66e24a3ba6`
- 4 bottom tabs: 基金 (Funds), 自选 (Watchlist), 排行 (Rankings), 我的 (Profile)
- 21 pages covering the same features as the web SPA (including AI chat, style drift, fund diagnosis, manager profile, attribution, penetration, thermometer, alerts)
- Entry point: `fund-analysis-miniapp/app.js`
- Config: `fund-analysis-miniapp/app.json` (pages, tabs, window settings)
- WeChat DevTools project config: `fund-analysis-miniapp/project.config.json`

**Key miniapp components**:
- `fund-card` — reusable fund card component (shows daily return, unit NAV, estimate badge)
- `estimate-banner` — real-time estimate display component
- `ai-float` — AI chat floating button

**Miniapp development workflow**: The miniapp must know the backend's LAN IP (not `localhost`). Run `sync-server.js` before opening in WeChat DevTools — it auto-detects the local IP and writes `config/server.json`. To manually sync:
```bash
cd fund-analysis-miniapp
node sync-server.js
```
Then recompile in WeChat DevTools.

### Database

- Flyway migrations: `V1__init_schema.sql` (14 tables), `V2__add_watchlist.sql`, `V3__add_is_estimate_to_fund_nav.sql`, `V4__add_chat_history.sql`, `V5__add_watchlist_purchase_info.sql` (adds purchase_amount, purchase_nav, purchase_date to user_watchlist), `V6__add_purchase_fee_rate.sql`, `V7__add_search_count_to_fund_info.sql`, `V8__add_performance_indexes.sql` (composite indexes for fund_nav queries), `V9__add_auto_invest.sql` (定投功能), `V10__add_purchase_confirmation.sql` (买入确认功能), `V11__add_market_region_to_fund_info.sql` (adds market_region for QDII fund geographic classification), `V12__add_watchlist_group.sql` (自选基金分组功能), `V13__add_sector_valuation.sql` (板块估值数据), `V14__add_user_alerts.sql` (用户预警系统), `V15__add_performance_indexes.sql` (温度计/排行榜/预警查询优化索引), `V16__add_portfolio.sql` (基金组合管理功能)
- Core tables: `fund_info`, `fund_nav` (with `is_estimate` flag for real-time estimates vs actual NAV), `fund_holding`, `fund_manager`, `fund_manager_map`, `fund_rating`, `health_score`, `style_drift`
- Portfolio tables: `user_portfolio` (user fund portfolios), `user_portfolio_item` (portfolio holdings with weights)
- Auth tables: `sys_user`, `sys_role` (ADMIN/USER/ADVISER), `sys_user_role`, `sys_operation_log`
- User features: `user_watchlist` (unique on user+fund, includes auto_invest and purchase_confirmation fields), `chat_history`
- System tables: `collection_task_log` (data collection task tracking)
- MyBatis-Plus: `id-type: auto`, logical delete enabled, underscore-to-camelCase mapping. Mappers use MyBatis-Plus annotations (no XML mapper files). Use `@TableField(updateStrategy = FieldStrategy.ALWAYS)` for fields that need to update to null
- Fund types: 1=股票型, 2=混合型, 3=债券型, 4=货币型, 5=另类, 6=FOF, 7=QDII. Domain has `FundType` and `FundStatus` enums with code-based lookup

### Data Flow

The system auto-fetches missing data from East Money on demand:
1. `FundController.getFundDetail()` — auto-fetches fund detail if fields are null
2. `FundController.getNavHistory()` — auto-collects NAV data if insufficient coverage
3. `FundDataService.listFunds()` — batch-fetches daily returns; calculates estimates from stock holdings when East Money actual data is unavailable
4. `DataSchedulerService` — scheduled tasks with trading day awareness:
   - **交易日9:25-19:00**: 只抓取估值数据（is_estimate=1），每5秒更新
   - **交易日19:00-22:00**: 每5秒抓取实际涨幅，获取后标记为 is_estimate=0
   - **非交易日**: 不抓取数据，前端显示上一个交易日的实际涨幅并标明日期
   - **9:00 pre-open**: 清理昨日过期估值数据
   - 午夜清理缓存（保留最近40天NAV）
   - 市场指数每5秒刷新
5. `TradingDayUtil` (`com.fundanalysis.common.util.TradingDayUtil`) — 交易日判断工具，包含2025-2026年中国法定节假日和调休工作日数据
6. `TiantianFundDataSourceAdapter` — caches sector data (30min TTL), market indices (30s), stock quotes (15s), and kline data (5min). Supports QDII fund holdings via `fetchQDIIHoldings()` method

### QDII Fund Handling (时差处理)

QDII funds invest in overseas markets (US, HK, etc.) and have timezone differences:

- **NAV date lag**: QDII fund NAV is published 1-2 days after the actual trading day (e.g., US Friday close → NAV published Saturday/Sunday in China)
- **Data sources**:
  - `refreshDailyNavRanking()` — fetches from East Money ranking API (stores as estimate with today's date for A-share funds)
  - `refreshQDIIFunds()` — fetches from Tencent API with correct navDate (every 10 seconds)
  - `fetchAndSaveActualNav()` — fetches actual NAV from East Money historical API (accepts navDate within 3 days)
- **Fund detection**: QDII funds identified by `fund_type=7` OR name containing: QDII, 全球, 海外, 纳斯达克, 标普, 日经, 恒生, 中概
- **Market region**: `fund_info.market_region` field (V11) classifies QDII funds by geographic focus (US/HK/EU/MIXED). `FundMarketRegionService` auto-classifies based on latest holdings data
- **Display logic**:
  - Fund list: QDII funds skip stock holdings estimate calculation (uses Tencent API data instead)
  - Fund detail estimate: Uses East Money estimate API (`fundgz.1234567.com.cn`) for QDII funds
  - Calendar: Includes estimate data for QDII funds (actual data has delay)

### Profit Calendar (收益日历)

Located in "我的" (Profile) page for both web and miniapp:

- **Data source**: `/users/watchlist/profit-calendar` API
- **Query logic**: Includes both actual and estimate data (not just `is_estimate=0`)
- **Daily profit calculation**: Based on funds that have data for that specific day (not all funds)
- **Missing fund handling**: If a fund lacks data for a day, its profit is excluded from that day's calculation
- **Year/all-time profit**: Uses latest available NAV (including estimates) for current value calculation

### Search Autocomplete (搜索自动补全)

Both web frontend and miniapp support real-time search suggestions:

- **Hot funds**: Shown when search input is focused and empty (from `/funds/suggestions` API with 5-min cache)
- **Real-time suggestions**: 300ms debounce, shows up to 8 matching funds
- **Layout**: Fund name on top, code below (easier to distinguish)
- **Web**: Inline dropdown below search input (z-index: 1000)
- **Miniapp**: Native input with dropdown overlay

### API Controllers

- `FundController` — fund listing, detail, NAV history, search, holdings, estimates, suggestions (hot funds), style drift detection, smart DCA backtest, holdings penetration, performance attribution
- `AnalysisController` — performance, risk metrics, health score, comparison
- `RankingController` — fund rankings by type
- `MarketController` — market index data, commodity indices, sector valuation, top holdings
- `WatchlistController` — user watchlist CRUD, profit calendar, buy/sell operations, auto-invest, portfolio risk/overlap analysis, watchlist groups
- `PortfolioController` — user fund portfolio CRUD, add/remove funds, benchmark comparison
- `ManagerController` — fund manager profile, performance, comparison
- `AlertController` — user alert CRUD, alert trigger logs
- `MarketThermometerController` — market temperature (PE percentile, stock-bond spread, sentiment)
- `AuthController` — login/register
- `UserController` — user profile
- `AdminController` — admin operations (data collection triggers)
- `AiController` — AI chat (SSE streaming + synchronous), chat history management

### AI Chat Protocols

**SSE streaming** (`GET /api/v1/ai/chat/stream`): token passed as query param (SSE can't set headers). Response format:
```
data: 你好
data: ！
data: [DONE]
```

**WebSocket** (`/ws/ai/chat?token=<jwt>`): used by miniapp. Client sends:
```json
{"type": "chat", "message": "...", "sessionId": "default"}
```
Server pushes:
```json
{"type": "token", "content": "你"}
{"type": "token", "content": "好"}
{"type": "done"}
```

## Key Configuration

- `application.yml`: server port 8080, MyBatis-Plus config, JWT settings, Knife4j/Swagger
- `application-dev.yml`: MySQL at `localhost:3306/fund_analysis` (root/123456)
- `fund.analysis.risk-free-rate`: 0.025 (2.5%) — used in Sharpe ratio calculations
- `fund.analysis.data-source.primary`: "tiantian" — primary data source adapter; `fund.analysis.data-source.fallback`: "eastmoney"
- `ai.*`: DashScope AI config — provider, api-key (env `DASHSCOPE_API_KEY`), model (`qwen-turbo`), fallback models, system prompt

### Environment Variables

| Variable | Purpose | Example |
|----------|---------|---------|
| `JAVA_HOME` | JDK path | `D:/jdk/jdk-21` |
| `DASHSCOPE_API_KEY` | Alibaba DashScope API key for AI | `sk-xxx` |
| `SPRING_PROFILES_ACTIVE` | Spring profile | `dev` / `prod` |

## API Documentation

Knife4j (Swagger) is available at: `http://localhost:8080/doc.html`

## Testing

Currently no test files exist in the project (`src/test/` is empty). Tests can be added using Spring Boot Test + JUnit 5.

## Error Handling

- `GlobalExceptionHandler` (`@RestControllerAdvice`) catches all exceptions and wraps them in `ApiResponse`
- Custom exceptions: `BusinessException` (400), `ResourceNotFoundException` (404)
- Validation errors return field-level messages joined by semicolons

### Error Codes

| Code | Meaning |
|------|---------|
| 200 | 成功 |
| 400 | 请求参数错误 / 业务异常 |
| 401 | 未认证 (JWT 缺失或过期) |
| 403 | 无权限 |
| 404 | 资源不存在 |
| 500 | 服务器内部错误 |

## Adding New Features

### Backend Workflow (Hexagonal Layering)
Dependency direction: **outer layers depend inward** — `api` → `application` → `domain` ← `infrastructure`. Infrastructure implements domain port interfaces; the domain layer has no outward dependencies.

1. **Domain model** (`domain/model/`) — Java `record` type
2. **Database entity** (`infrastructure/persistence/entity/`) — Lombok `@Data` class with `@TableName`
3. **Mapper** (`infrastructure/persistence/mapper/`) — extends `BaseMapper<Entity>` with `@Mapper`
4. **Port interface** (`application/port/`) — define outbound interface if the feature needs external data
5. **Service** (`application/service/`) — `@Service` with `@RequiredArgsConstructor`
6. **Controller** (`api/web/`) — `@RestController` returning `ApiResponse<T>`
7. **Flyway migration** (`resources/db/migration/`) — `V{N}__description.sql`

### Frontend Workflow
1. **API function** (`src/api/`) — import `api` from `./index`, export GET/POST functions
2. **Page component** (`src/views/`) — `<script setup>` with Composition API
3. **Router entry** (`src/router/index.js`) — lazy-loaded with `meta: { title }`

## Conventions

- Lombok used throughout backend (`@Slf4j`, `@RequiredArgsConstructor`, `@Data`, `@Builder`)
- All monetary/risk calculations use `BigDecimal` (never `double`)
- Chinese comments and UI text throughout — this is a Chinese-language application
- **Naming**: classes PascalCase, methods camelCase, constants UPPER_SNAKE_CASE
- **Logging**: use Lombok `@Slf4j`; log key operations
- **Transactions**: write operations use `@Transactional`
- **Validation**: use `@Valid` on request parameters
- **Exceptions**: throw `BusinessException` for business errors, `ResourceNotFoundException` for missing resources
- Spring profiles: `dev` (active by default)
- File upload: max 5MB, images only (configured in `application-dev.yml`, served via `WebMvcConfig`)
- Nginx proxies Swagger/Knife4j paths (`/doc.html`, `/swagger-resources`, `/v3/api-docs`) to backend
- VS Code Java settings: `.vscode/settings.json` points to `D:/jdk/jdk-21` and Maven settings at `D:/maven/apache-maven-3.9.12/conf/settings.xml`
- Deployment guide: `免费部署指南.md` at repo root covers free hosting options — Render (backend + MySQL), Railway (backend), Vercel (frontend), ngrok (local tunneling)
