# 基金分析系统 (Fund View / FundView)

一个中文互认基金分析平台，提供基金数据展示、业绩分析、风险评估、智能筛选、排行榜、AI 选基、模拟交易等全方位功能。支持 **Web** 与 **Android APK** 两种客户端。

![后端](https://img.shields.io/badge/Java%2021-Spring%20Boot%203.2.5-green) ![前端](https://img.shields.io/badge/Vue%203.4-Vite%205.3-blue) ![数据库](https://img.shields.io/badge/MySQL%208-Flyway-orange) ![AI](https://img.shields.io/badge/通义千问-百炼-purple)

## 功能概览

| 模块 | 能力 |
|------|------|
| 基金数据 | 列表、详情、净值走势、持仓信息、基金对比、智能筛选 |
| 业绩分析 | 收益率、风险指标、健康度评分、基金诊断、业绩归因、风格漂移、持仓穿透 |
| 排行榜 | 基金排行、今日涨幅榜、板块排名 |
| 行情中心 | 市场指数、大宗行情、美股行情、市场温度计、行业轮动、板块估值 |
| AI 智能 | AI 助手流式问答、AI 智能选基（量化 + 大模型） |
| 用户系统 | 注册登录、自选基金（分组/定投/买入确认）、自定义预警 |
| 组合与模拟 | 基金组合管理、虚拟账户模拟交易、智能定投 |
| 基金经理 | 经理档案、经理对比 |
| 主题系统 | 深色 / 浅色 / 跟随系统 三档模式，全局设计令牌，图表自动适配明暗 |

> 自动更新类数据（实时估值、盘中行情）在后台静默运行，页面不展示相关提示，不影响数据与排行正确性。

## 📸 项目截图

| 基金首页（市场概览） | 基金排行榜 |
|:---:|:---:|
| <img src="../screenshots/home.png" width="420" alt="基金首页市场概览"/> | <img src="../screenshots/ranking.png" width="420" alt="基金排行榜"/> |

| 基金涨幅榜 | 板块行情 |
|:---:|:---:|
| <img src="../screenshots/gain-rank.png" width="420" alt="基金涨幅榜"/> | <img src="../screenshots/sector.png" width="420" alt="板块行情"/> |

| 美股行情 | 智能筛选 |
|:---:|:---:|
| <img src="../screenshots/us-market.png" width="420" alt="美股行情"/> | <img src="../screenshots/filter.png" width="420" alt="智能筛选"/> |

| AI 智能选基 |
|:---:|
| <img src="../screenshots/ai-fund.png" width="420" alt="AI 智能选基"/> |

## 技术栈

- **后端**：Java 21 · Spring Boot 3.2.5 · MyBatis-Plus · MySQL · Redis · Flyway · WebSocket · JWT · Knife4j
- **前端**：Vue 3 · Vite · Element Plus · ECharts · Pinia · Vue Router · Axios · Sass
- **主题系统**：深色 / 浅色 / 跟随系统三档模式（CSS 自定义变量 + ECharts 动态主题适配）
- **移动端**：Capacitor 9（将 Web 产物打包为 Android APK）
- **外部数据源**：东方财富、新浪财经、腾讯财经
- **AI**：阿里云百炼（通义千问）

## 快速开始

### 环境要求

- JDK 21、Maven 3.8+（本机已装 3.9.12，直接用 `mvn` 命令）
- MySQL 8.x（数据库 `fund_analysis` 会自动通过 Flyway 建表）
- Redis（默认 `localhost:6379`）
- Node.js 18+

### 启动后端

```bash
cd fund-analysis
mvn spring-boot:run
```

### 启动前端

```bash
cd frontend
npm install
npm run dev
# 访问 http://localhost:3000（已配置 /api、/uploads、/ws 代理到 8080）
```

## 项目结构

```
fund-analysis/
├── src/main/               # Spring Boot 后端（六边形架构：API→应用→领域→基础设施）
│   └── resources/db/       # Flyway 数据库迁移 (V1~V20)
└── frontend/               # Vue 3 前端（含 Android 工程）
    └── src/
        ├── stores/background.js   # 主题状态（深色 / 浅色 / 跟随系统）
        ├── utils/echarts.js       # ECharts 入口（图表颜色自动适配明暗模式）
        ├── utils/charts.js        # 图表主题工具（chartThemeOf 实时读取 CSS 变量）
        └── assets/main.scss       # 全局设计令牌（主题色/圆角/阴影/涨跌色）
```

详细目录结构与模块说明见 [开发者文档.md](./开发者文档.md)。

## 构建与部署

### Web 部署

```bash
# 后端
mvn clean package -DskipTests
java -jar target/fund-analysis.jar --spring.profiles.active=prod

# 前端
cd frontend && npm run build   # 产物在 dist/，部署到 Nginx
```

### Android APK

```bash
cd frontend
npm run build                      # 构建 Web 产物
npx cap sync android               # 同步到 Android 工程
cd android && .\gradlew.bat assembleDebug
# 产物: android/app/build/outputs/apk/debug/app-debug.apk
```

> APK 连接后端请设置地址：`VITE_API_BASE=http://<服务器IP>:8080 npm run build`

## 环境变量

| 变量 | 说明 |
|------|------|
| `DB_HOST` · `DB_PORT` · `DB_NAME` · `DB_USERNAME` · `DB_PASSWORD` | 数据库连接 |
| `REDIS_HOST` · `REDIS_PORT` | Redis |
| `JWT_SECRET` | JWT 密钥（生产环境必设） |
| `DASHSCOPE_API_KEY` | 阿里云百炼 API Key（AI 功能） |
| `CORS_ALLOWED_ORIGINS` | CORS 白名单 |
| `VITE_API_BASE` | 前端 APK 指向的后端地址 |

## 文档

- [开发者文档](./开发者文档.md)：架构、项目结构、数据库设计、API 接口、配置、部署等完整说明

## License

Copyright © 2026 Fund View. All rights reserved.