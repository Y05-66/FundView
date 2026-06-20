-- =============================================
-- 基金分析系统 - 核心数据库表结构
-- Version: V1.0
-- =============================================

-- ----------------------------
-- 基金信息表
-- ----------------------------
CREATE TABLE fund_info (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    fund_code VARCHAR(10) NOT NULL COMMENT '基金代码',
    fund_name VARCHAR(100) NOT NULL COMMENT '基金名称',
    fund_type TINYINT NOT NULL COMMENT '基金类型: 1-股票型 2-混合型 3-债券型 4-货币型 5-另类 6-FOF 7-QDII',
    fund_sub_type VARCHAR(20) COMMENT '基金子类型',
    setup_date DATE COMMENT '成立日期',
    manage_company VARCHAR(100) COMMENT '基金管理公司',
    custodian VARCHAR(100) COMMENT '托管银行',
    benchmark VARCHAR(200) COMMENT '业绩比较基准',
    manage_fee_rate DECIMAL(5,4) COMMENT '管理费率',
    custodian_fee_rate DECIMAL(5,4) COMMENT '托管费率',
    total_shares DECIMAL(20,2) COMMENT '基金总份额(亿份)',
    net_asset DECIMAL(20,2) COMMENT '基金净资产(亿元)',
    status TINYINT DEFAULT 1 COMMENT '状态: 1-正常 2-暂停申购 3-暂停赎回 4-清盘',
    tags JSON COMMENT '标签列表',
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_fund_code (fund_code),
    INDEX idx_fund_type (fund_type),
    INDEX idx_fund_name (fund_name),
    INDEX idx_manage_company (manage_company)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='基金信息表';

-- ----------------------------
-- 基金净值表
-- ----------------------------
CREATE TABLE fund_nav (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    fund_code VARCHAR(10) NOT NULL COMMENT '基金代码',
    nav_date DATE NOT NULL COMMENT '净值日期',
    unit_nav DECIMAL(10,4) NOT NULL COMMENT '单位净值',
    cum_nav DECIMAL(10,4) COMMENT '累计净值',
    daily_return DECIMAL(8,4) COMMENT '日涨跌幅(%)',
    acc_return DECIMAL(8,4) COMMENT '累计收益率(%)',
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_fund_date (fund_code, nav_date),
    INDEX idx_nav_date (nav_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='基金净值表';

-- ----------------------------
-- 基金持仓表
-- ----------------------------
CREATE TABLE fund_holding (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    fund_code VARCHAR(10) NOT NULL COMMENT '基金代码',
    report_date DATE NOT NULL COMMENT '报告日期',
    stock_code VARCHAR(10) NOT NULL COMMENT '股票代码',
    stock_name VARCHAR(50) COMMENT '股票名称',
    stock_market VARCHAR(10) COMMENT '市场: SH/SZ',
    holding_ratio DECIMAL(6,4) COMMENT '持仓占比(%)',
    report_type TINYINT COMMENT '报告类型: 1-季报 2-半年报 3-年报',
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_holding (fund_code, report_date, stock_code),
    INDEX idx_report_date (report_date),
    INDEX idx_stock_code (stock_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='基金持仓表';

-- ----------------------------
-- 基金经理表
-- ----------------------------
CREATE TABLE fund_manager (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    manager_id VARCHAR(20) NOT NULL COMMENT '经理ID',
    manager_name VARCHAR(50) NOT NULL COMMENT '经理姓名',
    company VARCHAR(100) COMMENT '所属公司',
    work_years INT COMMENT '从业年限',
    education VARCHAR(100) COMMENT '学历',
    total_scale DECIMAL(20,2) COMMENT '管理总规模(亿元)',
    bio TEXT COMMENT '个人简介',
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_manager_id (manager_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='基金经理表';

-- ----------------------------
-- 基金-经理映射表
-- ----------------------------
CREATE TABLE fund_manager_map (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    fund_code VARCHAR(10) NOT NULL COMMENT '基金代码',
    manager_id VARCHAR(20) NOT NULL COMMENT '经理ID',
    start_date DATE COMMENT '任职开始日期',
    end_date DATE COMMENT '任职结束日期',
    is_current TINYINT DEFAULT 1 COMMENT '是否现任: 0-否 1-是',
    UNIQUE KEY uk_map (fund_code, manager_id, start_date),
    INDEX idx_manager_id (manager_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='基金-经理映射表';

-- ----------------------------
-- 基金评级表
-- ----------------------------
CREATE TABLE fund_rating (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    fund_code VARCHAR(10) NOT NULL COMMENT '基金代码',
    rating_date DATE NOT NULL COMMENT '评级日期',
    rating_source VARCHAR(50) NOT NULL COMMENT '评级来源: 晨星/银河/海通',
    rating_score INT COMMENT '评级分数: 1-5星',
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_rating (fund_code, rating_date, rating_source),
    INDEX idx_rating_date (rating_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='基金评级表';

-- ----------------------------
-- 健康度评分表
-- ----------------------------
CREATE TABLE health_score (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    fund_code VARCHAR(10) NOT NULL COMMENT '基金代码',
    score_date DATE NOT NULL COMMENT '评分日期',
    total_score DECIMAL(5,2) NOT NULL COMMENT '综合得分(0-100)',
    return_score DECIMAL(5,2) COMMENT '收益能力得分',
    risk_score DECIMAL(5,2) COMMENT '风险控制得分',
    manager_score DECIMAL(5,2) COMMENT '经理能力得分',
    holding_score DECIMAL(5,2) COMMENT '持仓质量得分',
    scale_score DECIMAL(5,2) COMMENT '规模适配得分',
    fee_score DECIMAL(5,2) COMMENT '费率竞争力得分',
    grade VARCHAR(5) COMMENT '评级等级: AAA/AA/A/BBB/BB/B',
    analysis_text TEXT COMMENT 'AI生成的评分解读',
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_health (fund_code, score_date),
    INDEX idx_score_date (score_date),
    INDEX idx_grade (grade)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='健康度评分表';

-- ----------------------------
-- 风格漂移检测表
-- ----------------------------
CREATE TABLE style_drift (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    fund_code VARCHAR(10) NOT NULL COMMENT '基金代码',
    detect_date DATE NOT NULL COMMENT '检测日期',
    drift_index DECIMAL(5,4) NOT NULL COMMENT '漂移指数(0-1)',
    style_before VARCHAR(20) COMMENT '漂移前风格',
    style_after VARCHAR(20) COMMENT '漂移后风格',
    drift_direction VARCHAR(50) COMMENT '漂移方向',
    analysis_text TEXT COMMENT '漂移分析',
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_drift (fund_code, detect_date),
    INDEX idx_detect_date (detect_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='风格漂移检测表';

-- ----------------------------
-- 采集任务日志表
-- ----------------------------
CREATE TABLE collection_task_log (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    task_name VARCHAR(100) NOT NULL COMMENT '任务名称',
    task_type VARCHAR(50) COMMENT '任务类型: fund_info/nav/holding',
    status TINYINT DEFAULT 0 COMMENT '状态: 0-运行中 1-成功 2-失败',
    start_time DATETIME COMMENT '开始时间',
    end_time DATETIME COMMENT '结束时间',
    records_processed INT DEFAULT 0 COMMENT '处理记录数',
    error_message TEXT COMMENT '错误信息',
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_task_name (task_name),
    INDEX idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='采集任务日志表';

-- ----------------------------
-- 用户表
-- ----------------------------
CREATE TABLE sys_user (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(50) NOT NULL COMMENT '用户名',
    phone VARCHAR(20) COMMENT '手机号',
    password_hash VARCHAR(200) COMMENT '密码哈希',
    nickname VARCHAR(50) COMMENT '昵称',
    avatar_url VARCHAR(500) COMMENT '头像URL',
    risk_level TINYINT COMMENT '风险等级: 1-5',
    status TINYINT DEFAULT 1 COMMENT '状态: 1-正常 2-禁用',
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_username (username),
    UNIQUE KEY uk_phone (phone)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户表';

-- ----------------------------
-- 角色表
-- ----------------------------
CREATE TABLE sys_role (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    role_code VARCHAR(30) NOT NULL COMMENT '角色编码',
    role_name VARCHAR(50) COMMENT '角色名称',
    description VARCHAR(200) COMMENT '角色描述',
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_role_code (role_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色表';

-- ----------------------------
-- 用户-角色映射表
-- ----------------------------
CREATE TABLE sys_user_role (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL COMMENT '用户ID',
    role_id BIGINT NOT NULL COMMENT '角色ID',
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_user_role (user_id, role_id),
    INDEX idx_role_id (role_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户-角色映射表';

-- ----------------------------
-- 操作日志表
-- ----------------------------
CREATE TABLE sys_operation_log (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT COMMENT '用户ID',
    username VARCHAR(50) COMMENT '用户名',
    operation VARCHAR(100) COMMENT '操作描述',
    method VARCHAR(200) COMMENT '请求方法',
    params TEXT COMMENT '请求参数',
    ip VARCHAR(50) COMMENT 'IP地址',
    duration BIGINT COMMENT '耗时(ms)',
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_user_id (user_id),
    INDEX idx_created_at (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='操作日志表';

-- ----------------------------
-- 初始数据
-- ----------------------------
INSERT INTO sys_role (role_code, role_name, description) VALUES
    ('ADMIN', '系统管理员', '拥有所有权限'),
    ('USER', '普通用户', '基础功能权限'),
    ('ADVISER', '理财顾问', '客户管理与方案定制权限');
