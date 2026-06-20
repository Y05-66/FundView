package com.fundanalysis.application.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fundanalysis.api.dto.AlertDto;
import com.fundanalysis.api.dto.PageResult;
import com.fundanalysis.infrastructure.persistence.entity.FundInfoEntity;
import com.fundanalysis.infrastructure.persistence.entity.UserAlertEntity;
import com.fundanalysis.infrastructure.persistence.entity.UserAlertLogEntity;
import com.fundanalysis.infrastructure.persistence.mapper.FundInfoMapper;
import com.fundanalysis.infrastructure.persistence.mapper.UserAlertLogMapper;
import com.fundanalysis.infrastructure.persistence.mapper.UserAlertMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 用户基金提醒服务
 * <p>
 * 管理用户的基金提醒规则，支持创建、更新、删除提醒，以及检查提醒是否触发。
 * 主要职责包括：
 * <ul>
 *   <li>获取用户的提醒列表（含基金名称）</li>
 *   <li>创建、更新、删除提醒规则（验证用户所有权）</li>
 *   <li>查询提醒触发日志（分页）</li>
 *   <li>检查基金当前值是否触发提醒，触发时记录日志</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AlertService {

    /** 用户提醒 Mapper */
    private final UserAlertMapper alertMapper;
    /** 用户提醒日志 Mapper */
    private final UserAlertLogMapper alertLogMapper;
    /** 基金信息 Mapper */
    private final FundInfoMapper fundInfoMapper;

    /**
     * 获取用户的提醒列表
     * <p>
     * 查询用户所有提醒规则，并关联基金信息获取基金名称。
     *
     * @param userId 用户ID
     * @return 提醒列表（含基金名称），按创建时间降序排列
     */
    public List<AlertDto> getUserAlerts(Long userId) {
        List<UserAlertEntity> alerts = alertMapper.selectList(
                new QueryWrapper<UserAlertEntity>()
                        .eq("user_id", userId)
                        .orderByDesc("created_at"));

        if (alerts.isEmpty()) {
            return new ArrayList<>();
        }

        // 批量查询基金名称
        List<String> fundCodes = alerts.stream()
                .map(UserAlertEntity::getFundCode)
                .distinct()
                .toList();
        Map<String, String> fundNameMap = fundInfoMapper.selectList(
                        new QueryWrapper<FundInfoEntity>()
                                .in("fund_code", fundCodes))
                .stream()
                .collect(Collectors.toMap(FundInfoEntity::getFundCode, FundInfoEntity::getFundName, (a, b) -> a));

        return alerts.stream()
                .map(alert -> AlertDto.builder()
                        .id(alert.getId())
                        .fundCode(alert.getFundCode())
                        .fundName(fundNameMap.getOrDefault(alert.getFundCode(), "未知基金"))
                        .alertType(alert.getAlertType())
                        .thresholdValue(alert.getThresholdValue())
                        .isActive(alert.getIsActive())
                        .lastTriggeredAt(alert.getLastTriggeredAt())
                        .createdAt(alert.getCreatedAt())
                        .build())
                .toList();
    }

    /**
     * 创建提醒规则
     *
     * @param userId      用户ID
     * @param fundCode    基金代码
     * @param alertType   提醒类型（nav_above/nav_below/return_above/return_below）
     * @param threshold   阈值
     * @return 创建的提醒DTO
     */
    @Transactional
    public AlertDto createAlert(Long userId, String fundCode, String alertType, BigDecimal threshold) {
        // 校验基金是否存在
        FundInfoEntity fund = fundInfoMapper.selectOne(
                new QueryWrapper<FundInfoEntity>()
                        .eq("fund_code", fundCode)
                        .select("fund_code", "fund_name"));
        if (fund == null) {
            throw new IllegalArgumentException("基金不存在: " + fundCode);
        }

        UserAlertEntity entity = new UserAlertEntity();
        entity.setUserId(userId);
        entity.setFundCode(fundCode);
        entity.setAlertType(alertType);
        entity.setThresholdValue(threshold);
        entity.setIsActive(1);
        alertMapper.insert(entity);

        log.info("创建提醒规则: 用户={}, 基金={}, 类型={}, 阈值={}", userId, fundCode, alertType, threshold);

        return AlertDto.builder()
                .id(entity.getId())
                .fundCode(fundCode)
                .fundName(fund.getFundName())
                .alertType(alertType)
                .thresholdValue(threshold)
                .isActive(1)
                .createdAt(entity.getCreatedAt())
                .build();
    }

    /**
     * 更新提醒规则
     * <p>
     * 验证提醒是否属于当前用户，然后更新提醒类型、阈值和激活状态。
     *
     * @param userId    用户ID
     * @param alertId   提醒规则ID
     * @param alertType 提醒类型（可为 null 表示不更新）
     * @param threshold 阈值（可为 null 表示不更新）
     * @param isActive  是否激活（可为 null 表示不更新）
     * @return true=更新成功，false=提醒不存在或不属于当前用户
     */
    @Transactional
    public boolean updateAlert(Long userId, Long alertId, String alertType, BigDecimal threshold, Integer isActive) {
        UserAlertEntity alert = alertMapper.selectById(alertId);
        if (alert == null || !alert.getUserId().equals(userId)) {
            log.warn("更新提醒失败: 提醒不存在或不属于当前用户, alertId={}, userId={}", alertId, userId);
            return false;
        }

        if (alertType != null) {
            alert.setAlertType(alertType);
        }
        if (threshold != null) {
            alert.setThresholdValue(threshold);
        }
        if (isActive != null) {
            alert.setIsActive(isActive);
        }
        alertMapper.updateById(alert);

        log.info("更新提醒规则: alertId={}, 用户={}, 类型={}, 阈值={}, 激活={}",
                alertId, userId, alert.getAlertType(), alert.getThresholdValue(), alert.getIsActive());
        return true;
    }

    /**
     * 删除提醒规则
     * <p>
     * 验证提醒是否属于当前用户，然后删除。
     *
     * @param userId  用户ID
     * @param alertId 提醒规则ID
     * @return true=删除成功，false=提醒不存在或不属于当前用户
     */
    @Transactional
    public boolean deleteAlert(Long userId, Long alertId) {
        UserAlertEntity alert = alertMapper.selectById(alertId);
        if (alert == null || !alert.getUserId().equals(userId)) {
            log.warn("删除提醒失败: 提醒不存在或不属于当前用户, alertId={}, userId={}", alertId, userId);
            return false;
        }

        alertMapper.deleteById(alertId);
        log.info("删除提醒规则: alertId={}, 用户={}", alertId, userId);
        return true;
    }

    /**
     * 获取用户的提醒触发日志（分页）
     *
     * @param userId 用户ID
     * @param page   页码（从1开始）
     * @param size   每页数量
     * @return 分页的日志列表
     */
    public PageResult<UserAlertLogEntity> getAlertLogs(Long userId, int page, int size) {
        QueryWrapper<UserAlertLogEntity> wrapper = new QueryWrapper<UserAlertLogEntity>()
                .eq("user_id", userId)
                .orderByDesc("created_at");

        // 计算总数
        long total = alertLogMapper.selectCount(wrapper);

        // 分页查询
        List<UserAlertLogEntity> records = alertLogMapper.selectList(
                wrapper.last("LIMIT " + size + " OFFSET " + (page - 1) * size));

        return PageResult.<UserAlertLogEntity>builder()
                .records(records)
                .total(total)
                .page(page)
                .size(size)
                .pages((int) Math.ceil((double) total / size))
                .build();
    }

    /**
     * 检查基金当前值是否触发用户的提醒规则
     * <p>
     * 根据提醒类型判断当前值是否满足触发条件：
     * <ul>
     *   <li>nav_above: 当前净值 >= 阈值</li>
     *   <li>nav_below: 当前净值 <= 阈值</li>
     *   <li>return_above: 当前涨幅 >= 阈值</li>
     *   <li>return_below: 当前涨幅 <= 阈值</li>
     * </ul>
     * 触发后自动记录日志并更新最近触发时间。
     *
     * @param userId        用户ID
     * @param fundCode      基金代码
     * @param currentValue  当前净值或涨幅值
     * @param alertType     提醒类型
     * @return 触发的提醒列表（可能为空）
     */
    @Transactional
    public List<AlertDto> checkAlerts(Long userId, String fundCode, BigDecimal currentValue, String alertType) {
        List<UserAlertEntity> activeAlerts = alertMapper.selectList(
                new QueryWrapper<UserAlertEntity>()
                        .eq("user_id", userId)
                        .eq("fund_code", fundCode)
                        .eq("is_active", 1)
                        .eq("alert_type", alertType));

        if (activeAlerts.isEmpty()) {
            return new ArrayList<>();
        }

        // 获取基金名称
        FundInfoEntity fund = fundInfoMapper.selectOne(
                new QueryWrapper<FundInfoEntity>()
                        .eq("fund_code", fundCode)
                        .select("fund_code", "fund_name"));
        String fundName = fund != null ? fund.getFundName() : "未知基金";

        List<AlertDto> triggeredAlerts = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();

        for (UserAlertEntity alert : activeAlerts) {
            boolean triggered = false;

            switch (alert.getAlertType()) {
                case "nav_above" -> triggered = currentValue.compareTo(alert.getThresholdValue()) >= 0;
                case "nav_below" -> triggered = currentValue.compareTo(alert.getThresholdValue()) <= 0;
                case "return_above" -> triggered = currentValue.compareTo(alert.getThresholdValue()) >= 0;
                case "return_below" -> triggered = currentValue.compareTo(alert.getThresholdValue()) <= 0;
                default -> log.warn("未知的提醒类型: {}", alert.getAlertType());
            }

            if (triggered) {
                // 记录触发日志
                String message = buildAlertMessage(alert, fundName, currentValue);
                UserAlertLogEntity logEntity = new UserAlertLogEntity();
                logEntity.setAlertId(alert.getId());
                logEntity.setUserId(userId);
                logEntity.setFundCode(fundCode);
                logEntity.setTriggerValue(currentValue);
                logEntity.setMessage(message);
                logEntity.setIsRead(0);
                alertLogMapper.insert(logEntity);

                // 更新最近触发时间
                alert.setLastTriggeredAt(now);
                alertMapper.updateById(alert);

                triggeredAlerts.add(AlertDto.builder()
                        .id(alert.getId())
                        .fundCode(fundCode)
                        .fundName(fundName)
                        .alertType(alert.getAlertType())
                        .thresholdValue(alert.getThresholdValue())
                        .isActive(alert.getIsActive())
                        .lastTriggeredAt(now)
                        .build());

                log.info("提醒触发: 用户={}, 基金={}, 类型={}, 阈值={}, 当前值={}",
                        userId, fundCode, alert.getAlertType(), alert.getThresholdValue(), currentValue);
            }
        }

        return triggeredAlerts;
    }

    /**
     * 构建提醒消息
     */
    private String buildAlertMessage(UserAlertEntity alert, String fundName, BigDecimal currentValue) {
        return switch (alert.getAlertType()) {
            case "nav_above" -> String.format("【净值提醒】%s 当前净值 %s，已高于设定阈值 %s",
                    fundName, currentValue.toPlainString(), alert.getThresholdValue().toPlainString());
            case "nav_below" -> String.format("【净值提醒】%s 当前净值 %s，已低于设定阈值 %s",
                    fundName, currentValue.toPlainString(), alert.getThresholdValue().toPlainString());
            case "return_above" -> String.format("【涨幅提醒】%s 当日涨幅 %s%%，已高于设定阈值 %s%%",
                    fundName, currentValue.toPlainString(), alert.getThresholdValue().toPlainString());
            case "return_below" -> String.format("【跌幅提醒】%s 当日跌幅 %s%%，已低于设定阈值 %s%%",
                    fundName, currentValue.toPlainString(), alert.getThresholdValue().toPlainString());
            default -> String.format("【提醒】%s 触发提醒，当前值 %s，阈值 %s",
                    fundName, currentValue.toPlainString(), alert.getThresholdValue().toPlainString());
        };
    }
}
