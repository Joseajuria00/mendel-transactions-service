package com.mendel.transactions.infrastructure.web.controller;

import com.mendel.transactions.application.service.TransactionService;
import com.mendel.transactions.infrastructure.web.dto.TransactionRequest;
import com.mendel.transactions.infrastructure.web.dto.TransactionStatusResponse;
import com.mendel.transactions.infrastructure.web.dto.TransactionSumResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/transactions")
@Tag(name = "Transactions", description = "Transaction management and transitive sum queries")
public class TransactionController {

    private final TransactionService transactionService;

    public TransactionController(TransactionService transactionService) {
        this.transactionService = transactionService;
    }

    @PutMapping("/{transaction_id}")
    @Operation(summary = "Create or update a transaction")
    public ResponseEntity<TransactionStatusResponse> createOrUpdateTransaction(
            @PathVariable("transaction_id") Long transactionId,
            @Valid @RequestBody TransactionRequest request) {
        transactionService.createOrUpdateTransaction(
                transactionId,
                request.amount(),
                request.type(),
                request.parentId()
        );
        return ResponseEntity.ok(TransactionStatusResponse.ok());
    }

    @GetMapping("/types/{type}")
    @Operation(summary = "Get transaction IDs by type")
    public ResponseEntity<List<Long>> getTransactionsByType(@PathVariable("type") String type) {
        return ResponseEntity.ok(transactionService.getTransactionIdsByType(type));
    }

    @GetMapping("/sum/{transaction_id}")
    @Operation(summary = "Get transitive sum for a transaction")
    public ResponseEntity<TransactionSumResponse> getTransitiveSum(
            @PathVariable("transaction_id") Long transactionId) {
        return ResponseEntity.ok(new TransactionSumResponse(transactionService.getTransitiveSum(transactionId)));
    }
}
