package com.novabank.accounts.api;

import com.novabank.accounts.application.PocketService;
import com.novabank.customers.api.CurrentCustomer;
import com.novabank.shared.api.FieldNotEditableException;
import com.novabank.shared.api.Money;
import com.novabank.shared.api.MoneyRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = AccountController.PATH + "/{accountId}/pockets", produces = MediaType.APPLICATION_JSON_VALUE)
class PocketController {

    private final PocketService pockets;

    PocketController(PocketService pockets) {
        this.pockets = pockets;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Créer une pocket")
    @ApiResponse(responseCode = "201", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "ACCOUNT_NOT_FOUND", content = @Content)
    @ApiResponse(responseCode = "409", description = "POCKET_LIMIT_REACHED ou POCKET_NAME_TAKEN", content = @Content)
    @ApiResponse(responseCode = "422", description = "ACCOUNT_NOT_ACTIVE", content = @Content)
    PocketDto create(@CurrentCustomer UUID customerId, @PathVariable UUID accountId,
            @Valid @RequestBody CreatePocketRequest request) {
        return PocketDto.from(pockets.create(customerId, accountId, request.name(), goal(request.goalAmount())));
    }

    @PatchMapping(path = "/{pocketId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Renommer ou changer l'objectif")
    @ApiResponse(responseCode = "200", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Validation ou FIELD_NOT_EDITABLE", content = @Content)
    @ApiResponse(responseCode = "404", description = "POCKET_NOT_FOUND", content = @Content)
    @ApiResponse(responseCode = "409", description = "POCKET_NAME_TAKEN, POCKET_CLOSED ou CONCURRENT_UPDATE",
            content = @Content)
    PocketDto update(@CurrentCustomer UUID customerId, @PathVariable UUID accountId, @PathVariable UUID pocketId,
            @Valid @RequestBody UpdatePocketRequest request) {
        FieldNotEditableException.throwIfAny(request.notEditable().keySet());
        return PocketDto.from(pockets.update(customerId, accountId, pocketId, request.name(),
                goal(request.goalAmount())));
    }

    @PostMapping("/{pocketId}/close")
    @Operation(summary = "Clôturer une pocket vide")
    @ApiResponse(responseCode = "200", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "POCKET_NOT_FOUND", content = @Content)
    @ApiResponse(responseCode = "409", description = "POCKET_NOT_EMPTY", content = @Content)
    PocketDto close(@CurrentCustomer UUID customerId, @PathVariable UUID accountId, @PathVariable UUID pocketId) {
        return PocketDto.from(pockets.close(customerId, accountId, pocketId));
    }

    private static Money goal(MoneyRequest request) {
        return request == null ? null : request.toMoney();
    }
}
