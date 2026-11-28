package com.mendel.transactions.infrastructure.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record TransactionRequest(
        @NotNull(message = "amount must not be null") BigDecimal amount,
        @NotBlank(message = "type must not be blank") String type,
        @JsonProperty("parent_id") Long parentId
) {
}
