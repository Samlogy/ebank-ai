package com.novabank.payments.api;

import com.novabank.customers.api.CurrentCustomer;
import com.novabank.payments.application.BulkTransferService;
import com.novabank.payments.application.BulkTransferView;
import com.novabank.payments.domain.BulkTransferException;
import com.novabank.payments.domain.TransferStatus;
import com.novabank.shared.api.StrongAuthentication;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = BulkTransferController.PATH, produces = MediaType.APPLICATION_JSON_VALUE)
class BulkTransferController {

    static final String PATH = "/api/v1/bulk-transfers";

    private static final String STEP_UP = "STEP_UP_REQUIRED : le lot attend un code OTP, son identifiant est dans "
            + "bulkTransferId";

    private final BulkTransferService transfers;
    private final StrongAuthentication strongAuthentication;

    BulkTransferController(BulkTransferService transfers, StrongAuthentication strongAuthentication) {
        this.transfers = transfers;
        this.strongAuthentication = strongAuthentication;
    }

    @PostMapping(path = "/preview", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Contrôler un virement groupé sans l'exécuter")
    @ApiResponse(responseCode = "200", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Corps invalide, moins de 2 ou plus de 50 lignes",
            content = @Content)
    @ApiResponse(responseCode = "404", description = "ACCOUNT_NOT_FOUND", content = @Content)
    @ApiResponse(responseCode = "422", description = "ACCOUNT_NOT_ACTIVE", content = @Content)
    BulkTransferPreviewDto preview(@CurrentCustomer UUID customerId,
            @Valid @RequestBody CreateBulkTransferRequest request) {
        return BulkTransferPreviewDto.from(transfers.preview(customerId, request.toOrder()));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Virer de l'argent à plusieurs comptes, tout ou rien")
    @ApiResponse(responseCode = "201", description = "EXECUTED, ou REJECTED faute de solde",
            content = @Content(schema = @Schema(implementation = BulkTransferDto.class)))
    @ApiResponse(responseCode = "400", description = "Corps invalide, moins de 2 ou plus de 50 lignes, "
            + "Idempotency-Key absente", content = @Content)
    @ApiResponse(responseCode = "401", description = STEP_UP, content = @Content)
    @ApiResponse(responseCode = "404", description = "ACCOUNT_NOT_FOUND", content = @Content)
    @ApiResponse(responseCode = "422", description = "INVALID_LINES avec les erreurs par ligne dans errors, "
            + "DAILY_LIMIT_EXCEEDED, ACCOUNT_NOT_ACTIVE ou IDEMPOTENCY_KEY_REUSED", content = @Content)
    ResponseEntity<Object> create(@CurrentCustomer UUID customerId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreateBulkTransferRequest request) {
        BulkTransferView transfer = transfers.create(customerId, idempotencyKey, request.toOrder(),
                strongAuthentication.isPresent());
        return transfer.status() == TransferStatus.PENDING_SCA ? stepUp(transfer)
                : ResponseEntity.created(URI.create(PATH + "/" + transfer.id())).body(BulkTransferDto.from(transfer));
    }

    @GetMapping("/{bulkTransferId}")
    @Operation(summary = "Statut global et statut par ligne")
    @ApiResponse(responseCode = "200", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "BULK_TRANSFER_NOT_FOUND", content = @Content)
    BulkTransferDto get(@CurrentCustomer UUID customerId, @PathVariable UUID bulkTransferId) {
        return BulkTransferDto.from(transfers.get(customerId, bulkTransferId));
    }

    @PostMapping("/{bulkTransferId}/confirm")
    @Operation(summary = "Confirmer après la saisie du code OTP")
    @ApiResponse(responseCode = "200", description = "EXECUTED, REJECTED ou EXPIRED",
            content = @Content(schema = @Schema(implementation = BulkTransferDto.class)))
    @ApiResponse(responseCode = "400", description = "Idempotency-Key absente", content = @Content)
    @ApiResponse(responseCode = "401", description = STEP_UP, content = @Content)
    @ApiResponse(responseCode = "404", description = "BULK_TRANSFER_NOT_FOUND", content = @Content)
    @ApiResponse(responseCode = "409", description = "CONCURRENT_UPDATE : expiré au même instant", content = @Content)
    @ApiResponse(responseCode = "422", description = "IDEMPOTENCY_KEY_REUSED", content = @Content)
    ResponseEntity<Object> confirm(@CurrentCustomer UUID customerId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey, @PathVariable UUID bulkTransferId) {
        BulkTransferView transfer = transfers.confirm(customerId, idempotencyKey, bulkTransferId,
                strongAuthentication.isPresent());
        return transfer.status() == TransferStatus.PENDING_SCA ? stepUp(transfer)
                : ResponseEntity.ok(BulkTransferDto.from(transfer));
    }

    /** Le gestionnaire commun ne connaît pas les erreurs par ligne. */
    @ExceptionHandler
    ResponseEntity<ProblemDetail> handle(BulkTransferException refused) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(refused.status(), refused.getMessage());
        problem.setProperty("code", refused.code());
        if (!refused.errors().isEmpty()) {
            problem.setProperty("errors", BulkTransferFindingDto.from(refused.errors()));
        }
        return ResponseEntity.status(refused.status()).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(problem);
    }

    /** Réponse et non exception : le lot en attente doit rester enregistré. */
    private static ResponseEntity<Object> stepUp(BulkTransferView transfer) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED,
                "Ce virement groupé doit être confirmé avec un code OTP");
        problem.setProperty("code", "STEP_UP_REQUIRED");
        problem.setProperty("bulkTransferId", transfer.id());
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.WWW_AUTHENTICATE, StrongAuthentication.CHALLENGE)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON).body(problem);
    }
}
