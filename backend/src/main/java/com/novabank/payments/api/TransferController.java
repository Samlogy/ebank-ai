package com.novabank.payments.api;

import com.novabank.customers.api.CurrentCustomer;
import com.novabank.payments.application.TransferService;
import com.novabank.payments.application.TransferView;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = TransferController.PATH, produces = MediaType.APPLICATION_JSON_VALUE)
class TransferController {

    static final String PATH = "/api/v1/transfers";

    private static final String STEP_UP = "STEP_UP_REQUIRED : le virement attend un code OTP, son identifiant est dans "
            + "transferId";

    private final TransferService transfers;
    private final StrongAuthentication strongAuthentication;

    TransferController(TransferService transfers, StrongAuthentication strongAuthentication) {
        this.transfers = transfers;
        this.strongAuthentication = strongAuthentication;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Virer de l'argent")
    @ApiResponse(responseCode = "201", description = "EXECUTED, ou REJECTED faute de solde",
            content = @Content(schema = @Schema(implementation = TransferDto.class)))
    @ApiResponse(responseCode = "400", description = "Corps ou montant invalide, Idempotency-Key absente",
            content = @Content)
    @ApiResponse(responseCode = "401", description = STEP_UP, content = @Content)
    @ApiResponse(responseCode = "404", description = "ACCOUNT_NOT_FOUND ou POCKET_NOT_FOUND", content = @Content)
    @ApiResponse(responseCode = "422", description = "DAILY_LIMIT_EXCEEDED, ACCOUNT_NOT_ACTIVE, "
            + "BENEFICIARY_NOT_FOUND, SAME_ACCOUNT ou IDEMPOTENCY_KEY_REUSED", content = @Content)
    ResponseEntity<Object> create(@CurrentCustomer UUID customerId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey, @Valid @RequestBody CreateTransferRequest request) {
        TransferView transfer = transfers.create(customerId, idempotencyKey, request.toOrder(),
                strongAuthentication.isPresent());
        return transfer.status() == TransferStatus.PENDING_SCA ? stepUp(transfer)
                : ResponseEntity.created(URI.create(PATH + "/" + transfer.id())).body(TransferDto.from(transfer));
    }

    @GetMapping("/{transferId}")
    @Operation(summary = "Statut d'un virement")
    @ApiResponse(responseCode = "200", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "TRANSFER_NOT_FOUND", content = @Content)
    TransferDto get(@CurrentCustomer UUID customerId, @PathVariable UUID transferId) {
        return TransferDto.from(transfers.get(customerId, transferId));
    }

    @PostMapping("/{transferId}/confirm")
    @Operation(summary = "Confirmer après la saisie du code OTP")
    @ApiResponse(responseCode = "200", description = "EXECUTED, REJECTED ou EXPIRED",
            content = @Content(schema = @Schema(implementation = TransferDto.class)))
    @ApiResponse(responseCode = "401", description = STEP_UP, content = @Content)
    @ApiResponse(responseCode = "404", description = "TRANSFER_NOT_FOUND", content = @Content)
    @ApiResponse(responseCode = "409", description = "CONCURRENT_UPDATE : expiré au même instant", content = @Content)
    @ApiResponse(responseCode = "422", description = "IDEMPOTENCY_KEY_REUSED", content = @Content)
    ResponseEntity<Object> confirm(@CurrentCustomer UUID customerId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey, @PathVariable UUID transferId) {
        TransferView transfer = transfers.confirm(customerId, idempotencyKey, transferId,
                strongAuthentication.isPresent());
        return transfer.status() == TransferStatus.PENDING_SCA ? stepUp(transfer)
                : ResponseEntity.ok(TransferDto.from(transfer));
    }

    /** Réponse et non exception : le virement en attente doit rester enregistré. */
    private static ResponseEntity<Object> stepUp(TransferView transfer) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED,
                "Ce virement doit être confirmé avec un code OTP");
        problem.setProperty("code", "STEP_UP_REQUIRED");
        problem.setProperty("transferId", transfer.id());
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.WWW_AUTHENTICATE, StrongAuthentication.CHALLENGE)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON).body(problem);
    }
}
