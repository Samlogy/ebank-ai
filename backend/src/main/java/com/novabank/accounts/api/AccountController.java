package com.novabank.accounts.api;

import com.novabank.accounts.application.AccountService;
import com.novabank.customers.api.CurrentCustomer;
import com.novabank.customers.api.CustomerDirectory;
import com.novabank.shared.api.FieldNotEditableException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = AccountController.PATH, produces = MediaType.APPLICATION_JSON_VALUE)
class AccountController {

    static final String PATH = "/api/v1/accounts";

    private final AccountService accounts;
    private final CustomerDirectory customers;

    AccountController(AccountService accounts, CustomerDirectory customers) {
        this.accounts = accounts;
        this.customers = customers;
    }

    @GetMapping
    @Operation(summary = "Mes comptes")
    List<AccountDto> list(@CurrentCustomer UUID customerId) {
        return accounts.list(customerId).stream().map(AccountDto::from).toList();
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Ouvrir un compte épargne")
    @ApiResponse(responseCode = "201", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "409", description = "ACCOUNT_LIMIT_REACHED", content = @Content)
    ResponseEntity<AccountDto> open(@CurrentCustomer UUID customerId,
            @Valid @RequestBody OpenAccountRequest request) {
        AccountDto account = AccountDto.from(accounts.openSavingsAccount(customerId));
        return ResponseEntity.created(URI.create(PATH + "/" + account.id())).body(account);
    }

    @GetMapping("/{accountId}")
    @Operation(summary = "Détail du compte")
    @ApiResponse(responseCode = "200", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "ACCOUNT_NOT_FOUND", content = @Content)
    AccountDto get(@CurrentCustomer UUID customerId, @PathVariable UUID accountId) {
        return AccountDto.from(accounts.get(customerId, accountId));
    }

    @PatchMapping(path = "/{accountId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Renommer le compte")
    @ApiResponse(responseCode = "200", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Validation ou FIELD_NOT_EDITABLE", content = @Content)
    @ApiResponse(responseCode = "404", description = "ACCOUNT_NOT_FOUND", content = @Content)
    @ApiResponse(responseCode = "409", description = "CONCURRENT_UPDATE", content = @Content)
    AccountDto rename(@CurrentCustomer UUID customerId, @PathVariable UUID accountId,
            @Valid @RequestBody RenameAccountRequest request) {
        FieldNotEditableException.throwIfAny(request.notEditable().keySet());
        return AccountDto.from(accounts.rename(customerId, accountId, request.label()));
    }

    @GetMapping("/{accountId}/rib")
    @Operation(summary = "RIB complet (consultation auditée)")
    @ApiResponse(responseCode = "200", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "ACCOUNT_NOT_FOUND", content = @Content)
    RibDto rib(@CurrentCustomer UUID customerId, @PathVariable UUID accountId) {
        return RibDto.of(accounts.viewRib(customerId, accountId), customers.displayNameOf(customerId));
    }
}
