package com.novabank.transactions.api;

import com.novabank.transactions.application.TransactionRebuild;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** {@code /api/v1/admin/**} exige le rôle ADMIN, voir {@code SecurityConfiguration}. */
@RestController
@RequestMapping(path = "/api/v1/admin/transactions", produces = MediaType.APPLICATION_JSON_VALUE)
class TransactionAdminController {

    private final TransactionRebuild rebuild;

    TransactionAdminController(TransactionRebuild rebuild) {
        this.rebuild = rebuild;
    }

    @PostMapping("/rebuild")
    @Operation(summary = "Reconstruire l'historique depuis le ledger")
    @ApiResponse(responseCode = "200", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "403", description = "ACCESS_DENIED", content = @Content)
    RebuildResult rebuild(Authentication admin) {
        return new RebuildResult(rebuild.run(admin.getName()));
    }

    /** @param entries écritures relues */
    record RebuildResult(int entries) {
    }
}
