package com.fundanalysis.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

/**
 * 用户信息DTO
 * <p>包含用户基本信息（用户名、手机号、昵称、头像）及风险等级</p>
 */
@Data
@Builder
@Schema(description = "用户信息DTO")
public class UserInfoDto {

    @Schema(description = "用户ID")
    private Long id;

    @Schema(description = "用户名")
    private String username;

    @Schema(description = "手机号(脱敏)")
    private String phone;

    @Schema(description = "昵称")
    private String nickname;

    @Schema(description = "头像URL")
    private String avatarUrl;

    @Schema(description = "风险等级: 1-5")
    private Integer riskLevel;
}
