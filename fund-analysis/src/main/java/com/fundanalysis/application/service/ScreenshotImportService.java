package com.fundanalysis.application.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundanalysis.infrastructure.ai.DashScopeAdapter;
import com.fundanalysis.infrastructure.persistence.entity.FundInfoEntity;
import com.fundanalysis.infrastructure.persistence.mapper.FundInfoMapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 截图导入服务
 * <p>
 * 支持用户上传支付宝基金交易截图，通过 AI 视觉模型识别其中的基金信息，
 * 然后批量添加到自选或更新持仓金额。
 * </p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScreenshotImportService {

    private final DashScopeAdapter dashScopeAdapter;
    private final FundInfoMapper fundInfoMapper;
    private final ObjectMapper objectMapper;

    /** 基金代码正则：6位数字 */
    private static final Pattern FUND_CODE_PATTERN = Pattern.compile("\\d{6}");

    /**
     * 识别截图中的基金信息
     *
     * @param imageBase64 图片的 base64 编码
     * @return 识别结果，包含基金列表和验证状态
     * @throws BusinessException 如果截图不是基金相关截图
     */
    public Map<String, Object> recognizeFunds(String imageBase64) {
        log.info("开始识别截图中的基金信息");

        // 1. 调用 AI 视觉模型识别截图
        String aiResponse = callVisionModel(imageBase64);

        // 2. 解析 AI 返回的结果（包含基金截图验证）
        Map<String, Object> parseResult = parseAiResponseWithValidation(aiResponse);

        // 3. 检查是否为基金相关截图
        Boolean isFundScreenshot = (Boolean) parseResult.get("isFundScreenshot");
        if (isFundScreenshot == null || !isFundScreenshot) {
            String reason = (String) parseResult.getOrDefault("reason", "上传的截图不是基金持仓或交易截图");
            throw new com.fundanalysis.api.web.BusinessException(reason);
        }

        // 4. 获取识别到的基金列表
        @SuppressWarnings("unchecked")
        List<Map<String, String>> recognizedFunds = (List<Map<String, String>>) parseResult.get("funds");
        if (recognizedFunds == null) {
            recognizedFunds = new ArrayList<>();
        }

        // 5. 验证基金代码是否存在于数据库
        List<Map<String, Object>> verifiedFunds = verifyFundCodes(recognizedFunds);

        // 6. 构建返回结果
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("funds", verifiedFunds);
        result.put("totalCount", verifiedFunds.size());
        result.put("validCount", verifiedFunds.stream()
                .filter(f -> Boolean.TRUE.equals(f.get("valid")))
                .count());

        log.info("截图识别完成: 总数={}, 有效={}", result.get("totalCount"), result.get("validCount"));
        return result;
    }

    /**
     * 调用视觉模型识别截图
     */
    private String callVisionModel(String imageBase64) {
        String prompt = """
                请判断这张截图是否来自主流基金投资类App或平台的基金相关页面
                （支付宝/蚂蚁财富、天天基金、蛋卷基金、雪球、微信理财通、京东金融、银行App、券商App等均可）。

                判断标准：
                1. 截图必须来自基金投资类App或基金的持仓/交易相关页面
                2. 内容必须是基金持仓明细、持仓列表、自选列表、交易记录、买入/卖出确认等包含基金信息的页面
                3. 其他无关截图（聊天、转账、购物、游戏等）视为不符合要求

                如果截图符合要求，请提取截图中的全部基金信息，以JSON格式返回：
                {
                  "isFundScreenshot": true,
                  "funds": [
                    {
                      "code": "基金代码（6位数字；截图中未显示则填空字符串，切不可编造）",
                      "name": "基金名称（必须尽量提取完整名称，用于代码缺失时兜底匹配）",
                      "amount": "持仓金额（市值）或交易金额，纯数字（截图中未显示则填空字符串）",
                      "type": "操作类型：hold（当前持仓）、buy（买入）、sell（卖出）"
                    }
                  ]
                }

                如果截图不符合要求（不是基金App的基金页面），请返回：
                {
                  "isFundScreenshot": false,
                  "reason": "不符合要求的原因说明"
                }

                注意事项：
                1. 截图中的多条基金信息必须全部返回，不要遗漏
                2. 识别不准确的代码不要编造，填空字符串交由后端按名称匹配
                3. 金额只保留数字，不要带货币符号和千分位逗号
                """;

        try {
            return dashScopeAdapter.chatWithVision(imageBase64, prompt);
        } catch (Exception e) {
            log.error("视觉模型调用失败: {}", e.getMessage());
            throw new RuntimeException("图片识别失败，请稍后重试");
        }
    }

    /**
     * 解析 AI 返回的 JSON 结果（包含基金截图验证）
     */
    private Map<String, Object> parseAiResponseWithValidation(String aiResponse) {
        Map<String, Object> result = new HashMap<>();
        result.put("isFundScreenshot", false);
        result.put("funds", new ArrayList<>());

        try {
            String jsonStr = extractJsonFromResponse(aiResponse);
            if (jsonStr == null || jsonStr.isBlank()) {
                log.warn("AI 响应中未找到有效的 JSON 数据");
                result.put("reason", "无法识别截图内容，请重新上传");
                return result;
            }

            JsonNode rootNode = objectMapper.readTree(jsonStr);

            // 兼容旧格式 isAlipay 字段，新格式为 isFundScreenshot
            boolean isFundScreenshot;
            if (rootNode.has("isFundScreenshot")) {
                isFundScreenshot = rootNode.get("isFundScreenshot").asBoolean(false);
            } else {
                isFundScreenshot = rootNode.has("isAlipay") && rootNode.get("isAlipay").asBoolean(false);
            }
            result.put("isFundScreenshot", isFundScreenshot);

            if (!isFundScreenshot) {
                String reason = rootNode.has("reason") ? rootNode.get("reason").asText("") : "上传的截图不是基金持仓或交易截图";
                result.put("reason", reason);
                return result;
            }

            // 解析基金列表
            if (rootNode.has("funds") && rootNode.get("funds").isArray()) {
                List<Map<String, String>> funds = new ArrayList<>();
                for (JsonNode item : rootNode.get("funds")) {
                    Map<String, String> fund = new HashMap<>();
                    fund.put("code", item.has("code") ? item.get("code").asText("") : "");
                    fund.put("name", item.has("name") ? item.get("name").asText("") : "");
                    fund.put("amount", item.has("amount") ? item.get("amount").asText("") : "");
                    fund.put("type", item.has("type") ? item.get("type").asText("hold") : "hold");

                    // 代码匹配 6 位数字，或名称非空（供后端按名称兜底匹配）
                    if (FUND_CODE_PATTERN.matcher(fund.get("code")).matches()
                            || (fund.get("name") != null && !fund.get("name").isBlank())) {
                        funds.add(fund);
                    }
                }
                result.put("funds", funds);
            }
        } catch (Exception e) {
            log.error("解析 AI 响应失败: {}", e.getMessage());
            result.put("reason", "解析截图内容失败，请重新上传");
        }

        return result;
    }

    /**
     * 从 AI 响应中提取 JSON 字符串
     */
    private String extractJsonFromResponse(String response) {
        if (response == null) return null;

        String trimmed = response.trim();

        // 尝试直接解析整个响应（数组或对象）
        if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
            return trimmed;
        }

        // 尝试从 markdown 代码块中提取 JSON 数组
        int jsonStart = trimmed.indexOf("[");
        int jsonEnd = trimmed.lastIndexOf("]");
        if (jsonStart >= 0 && jsonEnd > jsonStart) {
            return trimmed.substring(jsonStart, jsonEnd + 1);
        }

        // 尝试从 markdown 代码块中提取 JSON 对象
        int objStart = trimmed.indexOf("{");
        int objEnd = trimmed.lastIndexOf("}");
        if (objStart >= 0 && objEnd > objStart) {
            return trimmed.substring(objStart, objEnd + 1);
        }

        return null;
    }

    /**
     * 验证基金代码是否存在于数据库
     * <p>
     * 优先按代码精确匹配；代码缺失或未命中时，按基金名称在 fund_info 表中兜底匹配
     * （持仓截图常只展示基金名称而不展示 6 位代码）。
     */
    private List<Map<String, Object>> verifyFundCodes(List<Map<String, String>> recognizedFunds) {
        List<Map<String, Object>> verifiedFunds = new ArrayList<>();

        for (Map<String, String> fund : recognizedFunds) {
            String code = fund.get("code");
            String name = fund.get("name");
            Map<String, Object> verified = new LinkedHashMap<>(fund);

            // 1) 优先按代码查库
            FundInfoEntity fundInfo = null;
            if (code != null && FUND_CODE_PATTERN.matcher(code).matches()) {
                fundInfo = fundInfoMapper.selectOne(
                        new QueryWrapper<FundInfoEntity>()
                                .eq("fund_code", code)
                                .last("LIMIT 1"));
            }

            // 2) 代码缺失或未命中 → 按名称兜底匹配
            if (fundInfo == null && name != null && !name.isBlank()) {
                fundInfo = findFundByName(name);
                if (fundInfo != null) {
                    verified.put("code", fundInfo.getFundCode());
                }
            }

            if (fundInfo != null) {
                verified.put("valid", true);
                verified.put("fundName", fundInfo.getFundName());
                verified.put("fundType", fundInfo.getFundType());
                verified.put("fundTypeName", getFundTypeName(fundInfo.getFundType()));
                log.debug("基金验证通过: {} - {}", fundInfo.getFundCode(), fundInfo.getFundName());
            } else {
                verified.put("valid", false);
                verified.put("validMessage", code == null || code.isBlank() ? "未识别到有效基金信息" : "基金代码不存在");
                verified.put("fundName", name != null ? name : "");
                log.debug("基金代码不存在: {}", code);
            }

            verifiedFunds.add(verified);
        }

        return verifiedFunds;
    }

    /**
     * 按基金名称在数据库中匹配基金
     * <p>
     * 匹配顺序：1. 名称完全一致；2. 剥离分级后缀（A/C/T/E/联接/括号内容）后精确匹配；
     * 3. 基于核心名称包含匹配（名称超过4个字才启用，避免误匹配）。
     * 返回 null 表示未匹配到。
     */
    private FundInfoEntity findFundByName(String name) {
        String trimmed = name.trim();
        if (trimmed.isBlank()) {
            return null;
        }

        // 1) 精确匹配
        FundInfoEntity exact = fundInfoMapper.selectOne(
                new QueryWrapper<FundInfoEntity>()
                        .eq("fund_name", trimmed)
                        .last("LIMIT 1"));
        if (exact != null) {
            return exact;
        }

        // 2) 剥离分级后缀后再次精确匹配
        //    例如 "建信新兴市场混合(QDII)T" -> "建信新兴市场混合（存疑括号）"，先去尾字母再去括号
        String coreName = trimmed
                .replaceAll("[A-Za-z]+$", "")              // 去尾部份额字母（A/C/T/E等）
                .replaceAll("[（(].*?[)）]?$", "")          // 去尾部括号内容（如 (QDII)）
                .replaceAll("[A-Za-z]+$", "");             // 二次去尾字母（如 "混合(QDII)T" 剥离后可能残留）
        if (!coreName.equals(trimmed) && coreName.length() >= 4) {
            FundInfoEntity coreExact = fundInfoMapper.selectOne(
                    new QueryWrapper<FundInfoEntity>()
                            .eq("fund_name", coreName)
                            .last("LIMIT 1"));
            if (coreExact != null) {
                log.debug("按名称核心词精确匹配到基金: {} -> {}", trimmed, coreExact.getFundName());
                return coreExact;
            }
        }

        // 3) 核心名称包含匹配（优先），再退化为原始名称包含匹配
        String likeKey = (coreName.length() >= 4) ? coreName : trimmed;
        if (likeKey.length() >= 4) {
            List<FundInfoEntity> candidates = fundInfoMapper.selectList(
                    new QueryWrapper<FundInfoEntity>()
                            .like("fund_name", likeKey)
                            .orderByDesc("search_count")
                            .last("LIMIT 5"));
            if (candidates != null && !candidates.isEmpty()) {
                log.debug("按名称包含匹配到基金: {} -> {}", likeKey, candidates.get(0).getFundName());
                return candidates.get(0);
            }
        }

        return null;
    }

    /**
     * 获取基金类型名称
     */
    private String getFundTypeName(Integer type) {
        if (type == null) return "未知";
        return switch (type) {
            case 1 -> "股票型";
            case 2 -> "混合型";
            case 3 -> "债券型";
            case 4 -> "货币型";
            case 5 -> "另类";
            case 6 -> "FOF";
            case 7 -> "QDII";
            case 0 -> "未分类";
            default -> "未知";
        };
    }
}