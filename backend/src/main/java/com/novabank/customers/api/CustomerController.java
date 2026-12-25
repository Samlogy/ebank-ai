package com.novabank.customers.api;

import com.novabank.customers.application.CustomerProfileService;
import com.novabank.customers.domain.Address;
import com.novabank.shared.api.BusinessException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import java.util.TreeSet;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/v1/customers/me", produces = MediaType.APPLICATION_JSON_VALUE)
class CustomerController {

    private final CustomerProfileService profiles;

    CustomerController(CustomerProfileService profiles) {
        this.profiles = profiles;
    }

    @GetMapping
    @Operation(summary = "Profil du client connecté")
    @ApiResponse(responseCode = "200", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "403", description = "L'utilisateur n'est pas un client", content = @Content)
    CustomerProfile get(@CurrentCustomer UUID customerId) {
        return CustomerProfile.from(profiles.get(customerId));
    }

    @PatchMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Modifie le téléphone et l'adresse")
    @ApiResponse(responseCode = "200", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Validation (ProblemDetail)", content = @Content)
    @ApiResponse(responseCode = "403", description = "Client suspendu ou clôturé", content = @Content)
    @ApiResponse(responseCode = "409", description = "Profil modifié au même moment", content = @Content)
    CustomerProfile update(@CurrentCustomer UUID customerId, @Valid @RequestBody UpdateProfileRequest request) {
        if (!request.notEditable().isEmpty()) {
            throw new BusinessException("FIELD_NOT_EDITABLE", HttpStatus.BAD_REQUEST,
                    "Champs non modifiables : " + String.join(", ", new TreeSet<>(request.notEditable().keySet())));
        }
        Address address = request.address() == null ? null : request.address().toDomain();
        return CustomerProfile.from(profiles.updateContact(customerId, request.phone(), address));
    }
}
