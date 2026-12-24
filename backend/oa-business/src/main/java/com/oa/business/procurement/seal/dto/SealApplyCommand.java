package com.oa.business.procurement.seal.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 用印申请提交命令。
 */
public record SealApplyCommand(
        String title,
        String sealType,
        String documentName,
        Integer copies,
        LocalDate useDate,
        BigDecimal contractAmount,
        String counterparty,
        String remark) {
}