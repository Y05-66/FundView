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
     * @throws BusinessException 如果截图不是支付宝基金截图
     */
    public Map<String, Object> recognizeFunds(String imageBase64) {
        log.info("开始识别截图中的基金信息");

        // 1. 调用 AI 视觉模型识别截图
        String aiResponse = callVisionModel(imageBase64);

        // 2. 解析 AI 返回的结果（包含支付宝验证）
        Map<String, Object> parseResult = parseAiResponseWithValidation(aiResponse);

        // 3. 检查是否为支付宝截图
        Boolean isAlipay = (Boolean) parseResult.get("isAlipay");
        if (isAlipay == null || !isAlipay) {
            String reason = (String) parseResult.getOrDefault("reason", "上传的截图不是支付宝基金买入或卖出的截图");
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
                请先判断这张截图是否来自支付宝App的基金买入或卖出页面。

                判断标准：
                1. 截图中必须包含支付宝的UI风格（蓝色主题、支付宝logo、蚂蚁财富等标识）
                2. 截图内容必须是基金买入确认、卖出确认、交易记录、持仓明细等基金相关页面
                3. 如果是支付宝首页、转账页面、余额宝页面等非基金页面，视为不符合要求
                4. 如果是其他App（天天基金、蛋卷基金、微信理财通等）的截图，也视为不符合要求

                如果截图符合要求（是支付宝基金买入/卖出截图），请提取以下信息并以JSON格式返回：
                {
                  "isAlipay": true,
                  "funds": [
                    {
                      "code": "基金代码（6位数字）",
                      "name": "基金名称",
                      "amount": "买入或卖出金额（数字）",
                      "type": "操作类型：buy（买入）或 sell（卖出）"
                    }
                  ]
                }

                如果截图不符合要求（不是支付宝基金截图），请返回：
                {
                  "isAlipay": false,
                  "reason": "不符合要求的原因说明"
                }

                注意事项：
                1. 基金代码必须是6位数字
                2. 如果截图中没有基金信息，返回空数组
                3. 金额只保留数字，不要带货币符号
                """;

        try {
            return dashScopeAdapter.chatWithVision(imageBase64, prompt);
        } catch (Exception e) {
            log.error("视觉模型调用失败: {}", e.getMessage());
            throw new RuntimeException("图片识别失败，请稍后重试");
        }
    }

    /**
     * 解析 AI 返回的 JSON 结果（包含支付宝验证）
     */
    private Map<String, Object> parseAiResponseWithValidation(String aiResponse) {
        Map<String, Object> result = new HashMap<>();
        result.put("isAlipay", false);
        result.put("funds", new ArrayList<>());

        try {
            String jsonStr = extractJsonFromResponse(aiResponse);
            if (jsonStr == null || jsonStr.isBlank()) {
                log.warn("AI 响应中未找到有效的 JSON 数据");
                result.put("reason", "无法识别截图内容，请重新上传");
                return result;
            }

            JsonNode rootNode = objectMapper.readTree(jsonStr);

            // 检查是否为支付宝截图
            if (rootNode.has("isAlipay")) {
                boolean isAlipay = rootNode.get("isAlipay").asBoolean(false);
                result.put("isAlipay", isAlipay);

                if (!isAlipay) {
                    String reason = rootNode.has("reason") ? rootNode.get("reason").asText("") : "上传的截图不是支付宝基金买入或卖出的截图";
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
                        fund.put("type", item.has("type") ? item.get("type").asText("buy") : "buy");

                        if (FUND_CODE_PATTERN.matcher(fund.get("code")).matches()) {
                            funds.add(fund);
                        }
                    }
                    result.put("funds", funds);
                }
            } else {
                // 兼容旧格式（直接返回数组）
                result.put("isAlipay", true);
                List<Map<String, String>> funds = parseAiResponseLegacy(aiResponse);
                result.put("funds", funds);
            }
        } catch (Exception e) {
            log.error("解析 AI 响应失败: {}", e.getMessage());
            result.put("reason", "解析截图内容失败，请重新上传");
        }

        return result;
    }

    /**
     * 解析旧格式的 AI 响应（兼容处理）
     */
    private List<Map<String, String>> parseAiResponseLegacy(String aiResponse) {
        List<Map<String, String>> funds = new ArrayList<>();

        try {
            String jsonStr = extractJsonFromResponse(aiResponse);
            if (jsonStr == null || jsonStr.isBlank()) {
                return funds;
            }

            JsonNode arrayNode = objectMapper.readTree(jsonStr);
            if (!arrayNode.isArray()) {
                return funds;
            }

            for (JsonNode item : arrayNode) {
                Map<String, String> fund = new HashMap<>();
                fund.put("code", item.has("code") ? item.get("code").asText("") : "");
                fund.put("name", item.has("name") ? item.get("name").asText("") : "");
                fund.put("amount", item.has("amount") ? item.get("amount").asText("") : "");
                fund.put("type", item.has("type") ? item.get("type").asText("buy") : "buy");

                if (FUND_CODE_PATTERN.matcher(fund.get("code")).matches()) {
                    funds.add(fund);
                }
            }
        } catch (Exception e) {
            log.error("解析旧格式 AI 响应失败: {}", e.getMessage());
        }

        return funds;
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
     */
    private List<Map<String, Object>> verifyFundCodes(List<Map<String, String>> recognizedFunds) {
        List<Map<String, Object>> verifiedFunds = new ArrayList<>();

        for (Map<String, String> fund : recognizedFunds) {
            String code = fund.get("code");
            Map<String, Object> verified = new LinkedHashMap<>(fund);

            // 查询基金是否存在
            FundInfoEntity fundInfo = fundInfoMapper.selectOne(
                    new QueryWrapper<FundInfoEntity>()
                            .eq("fund_code", code)
                            .last("LIMIT 1"));

            if (fundInfo != null) {
                verified.put("valid", true);
                verified.put("fundName", fundInfo.getFundName());
                verified.put("fundType", fundInfo.getFundType());
                verified.put("fundTypeName", getFundTypeName(fundInfo.getFundType()));
                log.debug("基金验证通过: {} - {}", code, fundInfo.getFundName());
            } else {
                verified.put("valid", false);
                verified.put("validMessage", "基金代码不存在");
                log.debug("基金代码不存在: {}", code);
            }

            verifiedFunds.add(verified);
        }

        return verifiedFunds;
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
            default -> "未知";
        };
    }
}
