# 基金分析系统 (FundView)

一个中文 mutual fund 分析平台，提供基金数据展示、业绩分析、风险评估、智能筛选、盘前估值等功能。

[![Download APK](https://img.shields.io/badge/%F0%9F%93%A5-Android%20APK%20v1.0.0-blue?logo=android&logoColor=white)](https://github.com/Y05-66/FundView/releases/latest)

## 功能特性

- 📊 **基金数据展示** - 基金列表、详情、净值走势、持仓信息
- 📈 **业绩分析** - 收益率计算、同类排名、业绩归因
- ⚠️ **风险评估** - 波动率、最大回撤、夏普比率、健康度评分
- 🔍 **智能筛选** - 多条件筛选基金
- 💰 **实时估值** - 交易时段实时估算基金涨幅
- 🌅 **盘前估值** - 基于持仓股票盘前价格计算基金估值（美股/A股）
- 🇺🇸 **美股行情** - 三大指数、盘前/盘中/盘后分时段显示、自选基金
- 🤖 **AI 助手** - 基于大模型的智能问答
- 👤 **用户系统** - 注册登录、自选基金、个人中心

## 📸 项目截图

| 基金首页（市场概览） | 基金排行榜 |
|:---:|:---:|
| <img src="screenshots/home.png" width="420" alt="基金首页市场概览"/> | <img src="screenshots/ranking.png" width="420" alt="基金排行榜"/> |

| 基金涨幅榜 | 板块行情 |
|:---:|:---:|
| <img src="screenshots/gain-rank.png" width="420" alt="基金涨幅榜"/> | <img src="screenshots/sector.png" width="420" alt="板块行情"/> |

| 美股行情 | 智能筛选 |
|:---:|:---:|
| <img src="screenshots/us-market.png" width="420" alt="美股行情"/> | <img src="screenshots/filter.png" width="420" alt="智能筛选"/> |

| AI 智能选基 |
|:---:|
| <img src="screenshots/ai-fund.png" width="420" alt="AI 智能选基"/> |
## 技术栈


### 后端
- Java 21 + Spring Boot 3.2.5
- MyBatis-Plus 3.5.5
- MySQL 8.x + Flyway
- Redis 缓存
- Knife4j (Swagger) API 文档
- 多数据源：东方财富、新浪财经、腾讯财经

### 前端
- Vue 3 + Vite
- Element Plus UI
- ECharts 图表
- Pinia 状态管理

### 小程序
- 微信小程序原生框架
- ECharts 图表

## 快速开始

### 1. 环境准备

- JDK 21
- Maven 3.9+
- MySQL 8.x
- Redis
- Node.js 18+

### 2. 配置环境变量

```bash
cp .env.example .env
# 编辑 .env 文件，填入实际配置
```

### 3. 初始化数据库

```sql
CREATE DATABASE fund_analysis DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

### 4. 启动后端

```bash
cd fund-analysis
./mvnw.cmd clean package -DskipTests
./mvnw.cmd spring-boot:run
```

### 5. 启动前端

```bash
cd fund-analysis/frontend
npm install
npm run dev
```

### 6. 启动小程序

```bash
cd fund-analysis-miniapp
node sync-server.js
# 在微信开发者工具中导入项目
```

## 访问地址

| 服务 | 地址 |
|------|------|
| 前端 | http://localhost:3000 |
| 后端 API | http://localhost:8080 |
| API 文档 | http://localhost:8080/doc.html |

## 项目结构

```
├── fund-analysis/              # 后端 + 前端
│   ├── src/                    # Java 源码
│   ├── frontend/               # Vue 3 前端
│   ├── nginx/                  # Nginx 配置
│   └── pom.xml                 # Maven 配置
├── fund-analysis-miniapp/      # 微信小程序
├── .env.example                # 环境变量示例
└── .gitignore                  # Git 忽略规则
```

## 贡献指南

1. Fork 本仓库
2. 创建功能分支 (`git checkout -b feature/AmazingFeature`)
3. 提交更改 (`git commit -m 'Add some AmazingFeature'`)
4. 推送到分支 (`git push origin feature/AmazingFeature`)
5. 创建 Pull Request

## 许可证

本项目采用 MIT 许可证 - 详见 [LICENSE](LICENSE) 文件

## 联系方式

如有问题，请通过 GitHub Issues 反馈。
