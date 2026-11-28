package com.mendel.transactions.infrastructure.web.dto;

public record TransactionStatusResponse(String status) {

    public static TransactionStatusResponse ok() {
        return new TransactionStatusResponse("ok");
    }
}
