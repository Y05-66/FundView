# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Quick Start

```bash
# 1. Start backend + frontend (from repo root)
start.bat

# 2. Or manually:
cd fund-analysis && mvnw.cmd spring-boot:run       # Backend on :8080
cd fund-analysis/frontend && npm install && npm run dev  # Frontend on :3000

# 3. Stop
stop.bat   # kills processes on ports 8080 and 3000
```

## Project Overview

Fund Analysis System (基金分析系统) — a Chinese mutual fund analysis platform with a Java 21 / Spring Boot 3.2.5 backend, a Vue 3 SPA frontend, and a WeChat Mini Program frontend. Data is sourced from East Money (东方财富), Sina Finance (新浪财经), and Tencent Finance (腾讯财经) APIs. Supports pre-market valuation for US stocks and A-share auction pricing.

**Key docs** (in repo root, all in Chinese):
- `基金分析系统需求文档_V1.0.md` — requirements spec
- `fund-analysis/开发者文档.md` — ~35KB detailed developer guide (backend, frontend, miniapp)
- `免费部署指南.md` — free hosting deployment guide (Render, Railway, Vercel, ngrok)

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
- `start.bat` — syncs miniapp IP, then starts backend and frontend together
- `stop.bat` — kills processes on ports 8080 and 3000
- `start-ngrok.bat` — starts with ngrok tunnel for external access
- `update-miniapp-ip.bat` — updates miniapp server config with current LAN IP
- `auto-sync-miniapp-ip.bat` — non-interactive version of the above (for scheduled tasks)

### Infrastructure Requirements
- MySQL 8.x — database `fund_analysis`, schema managed by Flyway (`src/main/resources/db/migration/`)
- Redis — used for ranking cache, sector performance cache (with SCAN-based key deletion); other caching via ConcurrentHashMap
- JDK 21 — configured in `.vscode/settings.json` as `D:/jdk/jdk-21`
- Maven — settings at `D:/maven/apache-maven-3.9.12/conf/settings.xml`

### Production Deployment
```bash
# Database
CREATE DATABASE fund_analysis DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

# Backend (no separate application-prod.yml — use env vars to override application-dev.yml defaults)
cd fund-analysis
mvnw.cmd clean package -DskipTests
java -jar target/fund-analysis.jar --spring.profiles.active=prod

# Frontend (outputs to dist/ with chunk splitting: element-plus, echarts, vue-vendor, vendor)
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
│   └── util/          # Utility classes (TradingDayUtil, RedisCacheService)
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
- **Data source port**: `FundDataSourcePort` interface defines outbound data fetching. `TiantianFundDataSourceAdapter` implements it using East Money HTTP APIs (JSONP/HTML scraping). Uses Java 21 `HttpClient` with in-memory caching (ConcurrentHashMap-backed, not Spring Cache/Redis). Supports A-share, HK-share (via Tencent API), and US-share (via Tencent API) quotes.
- **AI port**: `AiPort` interface for AI chat. `DashScopeAdapter` implements it using Alibaba DashScope API (Qwen models) with OkHttp SSE. Supports multi-model fallback with health tracking — 3 consecutive failures marks model unavailable, auto-retry after 30 minutes. `AiController` exposes both SSE streaming and synchronous endpoints. WebSocket support also exists for the miniapp. A separate `DataUpdateWebSocketHandler` pushes real-time data update notifications to connected frontend clients.
- **SMS port**: `SmsServicePort` interface exists but has no implementation — a placeholder for future SMS functionality.
- **Holiday data**: `TradingDayUtil` has hardcoded 2025-2026 Chinese statutory holidays and adjusted workdays. **Important**: Add new year's data before December each year — the system will log warnings for 2027+ when holiday data is missing.
- **Auth**: No Spring Security filter chain. Auth is a custom MVC interceptor (`AuthInterceptor`) using JJWT. Endpoints excluded from auth: `/funds/**`, `/analysis/**`, `/rankings/**`, `/market/**`, `/users/watchlist/**`. Admin read-only endpoints are public; admin write endpoints require authentication. Only `/users/profile` and other user-specific endpoints require a Bearer token. Only `spring-security-crypto` is used (for password hashing).
- **Unified response**: All API responses use `ApiResponse<T>` with `code`, `message`, `data`, `timestamp`, `traceId`.

### Domain Analysis

- **AnalysisEngine**: Orchestrates performance and risk analysis using `ReturnCalculator` and `RiskCalculator`
- **Core formulas** (all in `ReturnCalculator` / `RiskCalculator`):
  - 年化收益率: `(1 + totalReturn) ^ (365 / days) - 1`
  - 波动率 (年化): `dailyStdDev * sqrt(252)`
  - 最大回撤: `(peak - trough) / peak`
  - 夏普比率: `(return - riskFreeRate) / volatility` (risk-free rate = 2.5%)
- **HealthScoreCalculator**: 6-dimension weighted scoring — Return (25%), Risk (25%), Manager (20%), Holding (15%), Scale (10%), Fee (5%)

### Frontend: Vue 3 SPA

- UI framework: Element Plus. Charts: ECharts. State: Pinia.
- API base: `/api/v1` (proxied to backend in dev, nginx in prod)
- Auth: Token stored in `localStorage`, attached via Axios request interceptor. **Guest mode**: most pages are accessible without login. 401 responses show a toast warning but do NOT force-redirect — supporting guest browsing. Only routes with `meta.requiresAuth` (portfolios, simulation) redirect to `/login`.
- **GET request caching**: Axios interceptor uses `sessionStorage` via `utils/cache.js` — per-endpoint TTL (market indices 5s, fund list 30s, analysis 2min, health score 5min). LRU eviction at 200 items.
- **Auto-retry**: Failed requests (network errors, 5xx) are retried up to 2 times with a 1s delay.
- **Real-time data**: WebSocket (`/ws/data-update`) is the primary push mechanism. Polling is only a fallback when WebSocket is disconnected. Components subscribe via pub/sub pattern (`ws.on('fund_list', callback)`).
- **SSE streaming**: AI chat uses `EventSource` for real-time token streaming (token passed as query param since EventSource doesn't support custom headers).
- Response interceptor unwraps `ApiResponse.data` automatically
- Path alias: `@` maps to `frontend/src/` (configured in vite.config.js)
- Vite dev server proxies `/api`, `/uploads` to `localhost:8080` and `/ws` to `localhost:8080` (WebSocket)
- CSS: Sass, dark-only design with 8 CSS-variable-based themes (pure-black, deep-blue, aurora, midnight, dark-green, warm-dark, ocean, rose). Theme applied synchronously in `index.html` before Vue mounts to prevent FOUC.
- Global search via `Ctrl+K` shortcut (`GlobalSearch.vue`)
- Responsive: desktop shows top nav menu; mobile (<768px) shows fixed bottom tab bar

### WeChat Mini Program (fund-analysis-miniapp/)

A native WeChat Mini Program sharing the same backend API. Built with WXML/WXSS/JS (no framework). Uses ECharts via `ec-canvas` adapter. 4 bottom tabs (模拟/行情/自选/我的), 28 pages, 13 components, 12 utility modules.

**Miniapp development workflow**: The miniapp must know the backend's LAN IP (not `localhost`). Run `sync-server.js` before opening in WeChat DevTools:
```bash
cd fund-analysis-miniapp
node sync-server.js
```

**Key miniapp patterns**:
- **Server config resolution** (3-level priority in `app.js`): manual config in `wx.getStorageSync('serverConfig')` → auto-synced `config/server.json` (from `sync-server.js`) → fallback `http://127.0.0.1:8080/api/v1`
- **LAN auto-discovery** (`utils/discovery.js`): probes common subnet IPs when server config is missing
- **Theme system**: 9 themes (8 dark + 1 light) via CSS variables in `app.wxss` + JS `Behavior` (`theme-behavior.js`) injected into pages
- **Market-aware refresh** (`utils/market.js`): `createRefreshTimer` only polls during trading hours (CN 9:30-15:00, US 21:30-04:00 CST)
- **AI chat**: WebSocket-based (`utils/ai.js`) with streaming token callbacks, heartbeat, reconnection. REST fallback available.
- **Request caching** (`utils/request.js`): per-type TTL (5s for lists, 1min sparklines, 10min sector rotation, 2min analysis), stored in `wx.setStorageSync`
- No npm dependencies — everything is vendored or hand-written. No `package.json`. WeChat DevTools handles building.

### Database

- Flyway migrations: V1–V19 in `src/main/resources/db/migration/`
- Core tables: `fund_info`, `fund_nav` (with `is_estimate` flag for real-time estimates vs actual NAV), `fund_holding`, `fund_manager`, `health_score`, `style_drift`
- User features: `user_watchlist`, `chat_history`, `user_portfolio`, `user_portfolio_item`
- Simulation: `sim_account`, `sim_trade`, `sim_position`, `sim_account_snapshot`
- Auth: `sys_user`, `sys_role` (ADMIN/USER/ADVISER), `sys_user_role`, `sys_operation_log`
- MyBatis-Plus: `id-type: auto`, logical delete enabled, underscore-to-camelCase mapping. Use `@TableField(updateStrategy = FieldStrategy.ALWAYS)` for fields that need to update to null
- Fund types: 1=股票型, 2=混合型, 3=债券型, 4=货币型, 5=另类, 6=FOF, 7=QDII

### Data Flow & Scheduling

The system auto-fetches missing data from East Money on demand:
1. `FundController.getFundDetail()` — auto-fetches fund detail if fields are null
2. `FundController.getNavHistory()` — auto-collects NAV data if insufficient coverage
3. `FundDataService.listFunds()` — batch-fetches daily returns; calculates estimates from stock holdings
4. `DataSchedulerService` — scheduled tasks with trading day awareness:
   - 交易日9:25-19:00: 估值数据（is_estimate=1），每5秒
   - 交易日19:00-22:00: 实际涨幅，每5秒，获取后 is_estimate=0
   - 非交易日: 不抓取，前端显示上一个交易日实际涨幅
   - 9:00 pre-open: 清理昨日过期估值
   - 午夜清理缓存（保留最近40天NAV）
   - 市场指数每5秒刷新
5. `DataUpdateWebSocketHandler` — pushes real-time update notifications to connected frontend clients

## Key Configuration

- `application.yml`: server port 8080, MyBatis-Plus config, JWT settings, Knife4j/Swagger
- `application-dev.yml`: MySQL at `localhost:3306/fund_analysis` (root/123456)
- `fund.analysis.risk-free-rate`: 0.025 (2.5%) — used in Sharpe ratio calculations
- `fund.analysis.data-source.primary`: "tiantian" — primary data source adapter
- `ai.*`: DashScope AI config — provider, api-key (env `DASHSCOPE_API_KEY`), model (`qwen-turbo`), fallback models, system prompt
- JWT: token expiration 24h, refresh expiration 7d. Secret configurable via `JWT_SECRET` env var

### Environment Variables

| Variable | Purpose | Example |
|----------|---------|---------|
| `JAVA_HOME` | JDK path | `D:/jdk/jdk-21` |
| `DB_HOST` | MySQL host | `localhost` |
| `DB_PORT` | MySQL port | `3306` |
| `DB_NAME` | Database name | `fund_analysis` |
| `DB_USERNAME` | Database username | `root` |
| `DB_PASSWORD` | Database password | `your_password` |
| `REDIS_HOST` | Redis host | `localhost` |
| `REDIS_PORT` | Redis port | `6379` |
| `JWT_SECRET` | JWT signing secret (change in production) | `your-secret-key` |
| `DASHSCOPE_API_KEY` | Alibaba DashScope API key for AI | `sk-xxx` |
| `SERVER_PORT` | Backend server port | `8080` |
| `MINIAPP_APPID` | WeChat Mini Program AppID | `wx3456...` |
| `CORS_ALLOWED_ORIGINS` | Allowed CORS origins (comma-separated) | `http://localhost:3000` |
| `SPRING_PROFILES_ACTIVE` | Spring profile | `dev` / `prod` |

## API Documentation

Knife4j (Swagger) is available at: `http://localhost:8080/doc.html`

## Testing

Currently no test files exist in the project (`src/test/` is empty). Tests can be added using Spring Boot Test + JUnit 5.

## Error Handling

- `GlobalExceptionHandler` (`@RestControllerAdvice`) catches all exceptions and wraps them in `ApiResponse`
- Custom exceptions: `BusinessException` (400), `ResourceNotFoundException` (404)
- Validation errors return field-level messages joined by semicolons
- Error codes: 200 (成功), 400 (业务异常), 401 (未认证), 403 (无权限), 404 (不存在), 500 (服务器错误)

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

### Miniapp Workflow
1. **API function** (`utils/api.js`) — add to the existing 70+ exported functions
2. **Page** (`pages/{name}/{name}.wxml/.wxss/.js/.json`) — use `theme-behavior.js` for theme support
3. **Route** — register in `app.json` `pages` array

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
- Nginx can proxy Swagger/Knife4j paths (`/doc.html`, `/swagger-resources`, `/v3/api-docs`) to backend; see `免费部署指南.md` for production setup
- VS Code Java settings: `.vscode/settings.json` points to `D:/jdk/jdk-21` and Maven settings at `D:/maven/apache-maven-3.9.12/conf/settings.xml`
