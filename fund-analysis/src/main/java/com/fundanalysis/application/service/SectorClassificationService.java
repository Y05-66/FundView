package com.fundanalysis.application.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fundanalysis.common.util.TradingDayUtil;
import com.fundanalysis.infrastructure.persistence.entity.FundInfoEntity;
import com.fundanalysis.infrastructure.persistence.entity.FundNavEntity;
import com.fundanalysis.infrastructure.persistence.mapper.FundInfoMapper;
import com.fundanalysis.infrastructure.persistence.mapper.FundNavMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class SectorClassificationService {

    private final FundInfoMapper fundInfoMapper;
    private final FundNavMapper fundNavMapper;
    private final ObjectMapper objectMapper;
    private final TradingDayUtil tradingDayUtil;

    /**
     * 板块/主题关键词映射
     */
    private static final Map<String, List<String>> SECTOR_KEYWORDS = new LinkedHashMap<>() {{
        // 科技板块
        put("CPO", List.of("CPO", "共封装光学", "光模块", "光通信", "光互联"));
        put("人工智能", List.of("人工智能", "AI", "智能", "机器学习", "深度学习"));
        put("机器人", List.of("机器人", "工业机器人", "服务机器人"));
        put("半导体", List.of("半导体", "芯片", "集成电路", "晶圆"));
        put("5G通信", List.of("5G", "6G", "通信", "物联网", "车联网"));
        put("云计算", List.of("云计算", "大数据", "数据", "算力"));
        put("互联网", List.of("互联网", "网络", "平台经济"));
        put("软件信息", List.of("软件", "信息技术", "计算机", "IT"));
        put("科技综合", List.of("科技", "科创", "创新科技", "高新"));

        // 新能源板块
        put("光伏", List.of("光伏", "太阳能", "硅", "HJT", "TOPCon", "钙钛矿"));
        put("锂电新能源", List.of("锂电", "锂电池", "新能源车", "动力电池", "储能"));
        put("风电", List.of("风电", "风力发电", "海上风电"));
        put("氢能", List.of("氢能", "氢能源", "燃料电池"));
        put("储能", List.of("储能", "新型储能", "电化学储能"));
        put("碳中和", List.of("碳中和", "低碳", "绿色", "ESG", "环保", "清洁"));
        put("电力", List.of("电力", "电网", "输配电", "特高压"));

        // 医药板块
        put("医药综合", List.of("医药", "医疗", "制药", "药"));
        put("生物科技", List.of("生物", "基因", "细胞", "免疫", "抗体"));
        put("医疗器械", List.of("医疗器械", "医疗设备", "体外诊断"));
        put("中药", List.of("中药", "中医", "中医药"));
        put("创新药", List.of("创新药", "新药", "CRO", "CDMO"));
        put("医疗服务", List.of("医疗服务", "医院", "连锁医疗"));

        // 消费板块
        put("白酒", List.of("白酒", "茅台", "酱酒"));
        put("食品饮料", List.of("食品", "饮料", "乳制品", "调味品"));
        put("消费电子", List.of("消费电子", "可穿戴", "智能穿戴"));
        put("家电", List.of("家电", "家用电器", "白色家电", "智能家居"));
        put("汽车", List.of("汽车", "新能源车", "智能驾驶", "自动驾驶", "车联网"));
        put("旅游酒店", List.of("旅游", "酒店", "航空", "出行"));
        put("教育", List.of("教育", "培训", "在线教育"));
        put("消费综合", List.of("消费", "消费升级", "内需", "零售"));

        // 金融板块
        put("银行", List.of("银行", "银行业"));
        put("证券", List.of("证券", "券商", "投行"));
        put("保险", List.of("保险", "寿险", "财险"));
        put("金融综合", List.of("金融", "金融科技", "互联网金融"));

        // 地产基建
        put("房地产", List.of("房地产", "地产", "物业", "商业地产"));
        put("基建", List.of("基建", "基础设施", "城投"));
        put("建材", List.of("建材", "水泥", "玻璃", "陶瓷"));

        // 周期板块
        put("钢铁", List.of("钢铁", "特钢", "普钢"));
        put("煤炭", List.of("煤炭", "焦煤", "焦炭"));
        put("石油石化", List.of("石油", "石化", "天然气", "油气"));
        put("有色金属", List.of("有色", "铜", "铝", "锌", "黄金", "贵金属", "稀土"));
        put("化工", List.of("化工", "化学", "新材料"));

        // 农业板块
        put("农业", List.of("农业", "种植", "养殖", "畜牧", "饲料", "种业"));

        // 传媒娱乐
        put("传媒", List.of("传媒", "影视", "电影", "电视剧"));
        put("游戏", List.of("游戏", "电竞", "手游", "网络游戏"));

        // 军工板块
        put("军工", List.of("军工", "国防", "航空航天", "导弹", "卫星"));

        // 交通运输
        put("物流", List.of("物流", "快递", "供应链"));
        put("航运港口", List.of("航运", "港口", "船舶"));
        put("铁路公路", List.of("铁路", "公路", "轨道交通"));

        // 其他主题
        put("国企改革", List.of("国企", "央企", "国企改革"));
        put("北交所", List.of("北交所", "新三板"));
        put("沪深港通", List.of("沪港通", "深港通", "港股通", "互联互通"));
        put("养老", List.of("养老", "老龄", "银发"));
        put("安全", List.of("安全", "网安", "信息安全", "网络安全"));
    }};

    /**
     * 获取所有概念板块列表
     */
    public List<SectorInfo> getAllSectors() {
        return SECTOR_KEYWORDS.entrySet().stream()
                .map(e -> new SectorInfo(e.getKey(), e.getValue()))
                .toList();
    }

    /**
     * 获取行业板块列表
     */
    public List<SectorInfo> getIndustrySectors() {
        return INDUSTRY_KEYWORDS.entrySet().stream()
                .map(e -> new SectorInfo(e.getKey(), e.getValue()))
                .toList();
    }

    /**
     * 获取基金所属板块
     */
    public List<String> detectSectors(String fundName) {
        if (fundName == null) return List.of();

        List<String> sectors = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : SECTOR_KEYWORDS.entrySet()) {
            for (String keyword : entry.getValue()) {
                if (fundName.contains(keyword)) {
                    sectors.add(entry.getKey());
                    break;
                }
            }
        }
        return sectors;
    }

    /**
     * 获取板块基金列表
     */
    public Map<String, List<FundInfoEntity>> getSectorFunds() {
        List<FundInfoEntity> allFunds = fundInfoMapper.selectList(
                new QueryWrapper<FundInfoEntity>()
                        .eq("status", 1)
                        .in("fund_type", 1, 2)  // 只看股票型和混合型
        );

        Map<String, List<FundInfoEntity>> sectorMap = new LinkedHashMap<>();

        for (FundInfoEntity fund : allFunds) {
            List<String> sectors = detectSectors(fund.getFundName());
            for (String sector : sectors) {
                sectorMap.computeIfAbsent(sector, k -> new ArrayList<>()).add(fund);
            }
        }

        // Sort by fund count descending
        return sectorMap.entrySet().stream()
                .sorted((a, b) -> b.getValue().size() - a.getValue().size())
                .collect(Collectors.toMap(
                        Map.Entry::getKey,
                        Map.Entry::getValue,
                        (e1, e2) -> e1,
                        LinkedHashMap::new
                ));
    }

    /**
     * 获取板块统计
     */
    public Map<String, Integer> getSectorStatistics() {
        Map<String, List<FundInfoEntity>> sectorFunds = getSectorFunds();
        return sectorFunds.entrySet().stream()
                .collect(Collectors.toMap(
                        Map.Entry::getKey,
                        e -> e.getValue().size(),
                        (e1, e2) -> e1,
                        LinkedHashMap::new
                ));
    }

    /**
     * 获取指定板块的基金列表
     */
    public List<FundInfoEntity> getFundsBySector(String sector) {
        List<String> keywords = SECTOR_KEYWORDS.get(sector);
        if (keywords == null) return List.of();

        List<FundInfoEntity> allFunds = fundInfoMapper.selectList(
                new QueryWrapper<FundInfoEntity>()
                        .eq("status", 1)
                        .in("fund_type", 1, 2)
        );

        return allFunds.stream()
                .filter(fund -> {
                    String name = fund.getFundName();
                    return keywords.stream().anyMatch(name::contains);
                })
                .toList();
    }

    /**
     * 基金类型兜底映射（无板块关键词时使用）
     */
    private static final Map<Integer, String> FALLBACK_TYPE_MAP = new LinkedHashMap<>() {{
        put(1, "股票型");
        put(2, "混合型");
        put(3, "债券型");
        put(4, "货币型");
        put(5, "另类投资");
        put(6, "FOF");
        put(7, "QDII");
    }};

    /**
     * 子类型到板块的映射
     */
    private static final Map<String, List<String>> SUB_TYPE_TO_SECTOR = new LinkedHashMap<>() {{
        put("科技主题", List.of("科技综合"));
        put("消费主题", List.of("消费综合"));
        put("医药主题", List.of("医药综合"));
        put("金融主题", List.of("金融综合"));
        put("人工智能主题", List.of("人工智能"));
        put("新能源主题", List.of("锂电新能源"));
        put("数字经济主题", List.of("云计算", "软件信息"));
        put("低碳主题", List.of("碳中和"));
        put("ESG主题", List.of("碳中和"));
        put("军工主题", List.of("军工"));
        put("碳中和主题", List.of("碳中和"));
        put("半导体主题", List.of("半导体"));
        put("汽车主题", List.of("汽车"));
        put("芯片主题", List.of("半导体"));
        put("环保主题", List.of("碳中和"));
        put("农业主题", List.of("农业"));
        put("地产主题", List.of("房地产"));
        put("光伏主题", List.of("光伏"));
        put("传媒主题", List.of("传媒"));
        put("白酒主题", List.of("白酒"));
        put("红利型", List.of("高股息"));
        put("蓝筹型", List.of("蓝筹"));
    }};

    /**
     * 根据基金名称和子类型检测板块（合并关键词匹配和子类型映射）
     */
    public List<String> detectSectorsFull(String fundName, String fundSubType) {
        Set<String> sectors = new LinkedHashSet<>();

        // 1. 关键词匹配基金名称
        if (fundName != null) {
            for (Map.Entry<String, List<String>> entry : SECTOR_KEYWORDS.entrySet()) {
                for (String keyword : entry.getValue()) {
                    if (fundName.contains(keyword)) {
                        sectors.add(entry.getKey());
                        break;
                    }
                }
            }
        }

        // 2. 子类型映射
        if (fundSubType != null && !fundSubType.isBlank()) {
            List<String> mapped = SUB_TYPE_TO_SECTOR.get(fundSubType);
            if (mapped != null) {
                sectors.addAll(mapped);
            }
        }

        return new ArrayList<>(sectors);
    }

    /**
     * 为所有基金打板块标签
     */
    public int tagAllFunds() {
        List<FundInfoEntity> funds = fundInfoMapper.selectList(null);
        int updated = 0;

        for (FundInfoEntity fund : funds) {
            List<String> sectors = detectSectorsFull(fund.getFundName(), fund.getFundSubType());

            // 无板块匹配时，用基金类型兜底
            if (sectors.isEmpty() && fund.getFundType() != null) {
                String fallback = FALLBACK_TYPE_MAP.get(fund.getFundType());
                if (fallback != null) {
                    sectors = List.of(fallback);
                }
            }

            if (!sectors.isEmpty()) {
                try {
                    String tagsJson = objectMapper.writeValueAsString(sectors);
                    fund.setTags(tagsJson);
                    fundInfoMapper.updateById(fund);
                    updated++;
                } catch (Exception e) {
                    log.debug("Failed to tag fund {}: {}", fund.getFundCode(), e.getMessage());
                }
            }
        }

        log.info("Tagged {} funds with sectors", updated);
        return updated;
    }

    /**
     * Sector info record
     */
    public record SectorInfo(
            String name,
            List<String> keywords
    ) {}

    /**
     * 行业板块关键词映射（与概念板块不同）
     */
    private static final Map<String, List<String>> INDUSTRY_KEYWORDS = new LinkedHashMap<>() {{
        put("银行", List.of("银行"));
        put("证券", List.of("证券", "券商"));
        put("保险", List.of("保险"));
        put("房地产", List.of("房地产", "地产"));
        put("医药", List.of("医药", "医疗", "制药", "生物", "创新药", "中药", "疫苗"));
        put("食品饮料", List.of("食品", "饮料", "白酒", "乳制品", "调味品"));
        put("家电", List.of("家电", "家用电器", "智能家居"));
        put("汽车", List.of("汽车", "新能源车", "智能驾驶", "自动驾驶"));
        put("电子", List.of("电子", "半导体", "芯片", "消费电子", "元器件"));
        put("计算机", List.of("计算机", "软件", "信息技术", "IT", "信创"));
        put("通信", List.of("通信", "5G", "6G", "光通信", "光纤"));
        put("传媒", List.of("传媒", "影视", "游戏", "广告", "出版"));
        put("军工", List.of("军工", "国防", "航空航天", "导弹", "卫星"));
        put("农业", List.of("农业", "种植", "养殖", "畜牧", "饲料", "种业"));
        put("钢铁", List.of("钢铁", "特钢"));
        put("煤炭", List.of("煤炭", "焦煤"));
        put("有色金属", List.of("有色", "铜", "铝", "黄金", "贵金属", "稀土", "锂"));
        put("化工", List.of("化工", "化学", "新材料", "石化"));
        put("建材", List.of("建材", "水泥", "玻璃", "陶瓷"));
        put("电力", List.of("电力", "电网", "特高压", "新能源发电"));
        put("交通运输", List.of("物流", "航运", "港口", "铁路", "公路", "航空"));
        put("机械设备", List.of("机械", "设备", "工业母机", "自动化"));
        put("纺织服装", List.of("纺织", "服装", "时尚"));
        put("商业贸易", List.of("商业", "贸易", "零售", "电商"));
        put("休闲服务", List.of("旅游", "酒店", "餐饮", "休闲"));
        put("公用事业", List.of("公用事业", "水务", "燃气", "环保"));
    }};

    /**
     * Calculate sector performance from database fund data.
     * @param type "concept" for concept sectors, "industry" for industry sectors
     */
    public List<Map<String, String>> calculateSectorPerformanceFromDb(String type) {
        LocalDate today = LocalDate.now();
        // 非交易日使用上一个交易日的数据
        LocalDate queryDate = tradingDayUtil.isTradingDay(today) ? today : tradingDayUtil.getPreviousTradingDay(today);

        // 1. Get all active stock/mixed funds
        QueryWrapper<FundInfoEntity> fundWrapper = new QueryWrapper<>();
        fundWrapper.eq("status", 1).in("fund_type", 1, 2);
        if ("concept".equals(type)) {
            fundWrapper.isNotNull("tags").ne("tags", "");
        }
        List<FundInfoEntity> funds = fundInfoMapper.selectList(fundWrapper);

        // 2. Get today's daily returns
        List<String> fundCodes = funds.stream().map(FundInfoEntity::getFundCode).toList();
        if (fundCodes.isEmpty()) return List.of();

        QueryWrapper<FundNavEntity> navWrapper = new QueryWrapper<>();
        navWrapper.in("fund_code", fundCodes)
                .eq("nav_date", queryDate)
                .isNotNull("daily_return");
        List<FundNavEntity> navList = fundNavMapper.selectList(navWrapper);

        Map<String, BigDecimal> returnMap = new HashMap<>();
        for (FundNavEntity nav : navList) {
            returnMap.put(nav.getFundCode(), nav.getDailyReturn());
        }

        // 3. Group by sector and calculate average return
        Map<String, List<BigDecimal>> sectorReturns = new LinkedHashMap<>();

        for (FundInfoEntity fund : funds) {
            BigDecimal ret = returnMap.get(fund.getFundCode());
            if (ret == null) continue;

            if ("concept".equals(type)) {
                // Concept sectors: use tags
                if (fund.getTags() == null || fund.getTags().isBlank()) continue;
                try {
                    List<String> tags = objectMapper.readValue(fund.getTags(),
                            new com.fasterxml.jackson.core.type.TypeReference<>() {});
                    for (String tag : tags) {
                        sectorReturns.computeIfAbsent(tag, k -> new ArrayList<>()).add(ret);
                    }
                } catch (Exception ignored) {}
            } else {
                // Industry sectors: match fund name against industry keywords
                String fundName = fund.getFundName();
                if (fundName == null) continue;
                boolean matched = false;
                for (Map.Entry<String, List<String>> entry : INDUSTRY_KEYWORDS.entrySet()) {
                    for (String kw : entry.getValue()) {
                        if (fundName.contains(kw)) {
                            sectorReturns.computeIfAbsent(entry.getKey(), k -> new ArrayList<>()).add(ret);
                            matched = true;
                            break;
                        }
                    }
                    if (matched) break;
                }
            }
        }

        // 4. Build result
        List<Map<String, String>> result = new ArrayList<>();
        for (Map.Entry<String, List<BigDecimal>> entry : sectorReturns.entrySet()) {
            List<BigDecimal> returns = entry.getValue();
            if (returns.isEmpty()) continue;

            BigDecimal sum = returns.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal avg = sum.divide(BigDecimal.valueOf(returns.size()), 2, RoundingMode.HALF_UP);

            Map<String, String> sector = new LinkedHashMap<>();
            sector.put("code", "DB_" + entry.getKey());
            sector.put("name", entry.getKey());
            sector.put("price", returns.size() + "只");
            sector.put("changePct", avg.toPlainString());
            sector.put("changeAmt", "");
            result.add(sector);
        }

        result.sort((a, b) -> {
            BigDecimal va = new BigDecimal(a.get("changePct"));
            BigDecimal vb = new BigDecimal(b.get("changePct"));
            return vb.compareTo(va);
        });

        log.info("Calculated {} {} sector performance from database ({} sectors found)",
                type, "concept".equals(type) ? "concept" : "industry", result.size());
        return result;
    }
}
