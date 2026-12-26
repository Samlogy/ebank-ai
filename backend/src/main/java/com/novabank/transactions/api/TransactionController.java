package com.novabank.transactions.api;

import com.novabank.customers.api.CurrentCustomer;
import com.novabank.transactions.application.TransactionService;
import com.novabank.transactions.domain.TransactionFilter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/transactions")
class TransactionController {

    private static final Logger log = LoggerFactory.getLogger(TransactionController.class);
    private static final String CSV = "text/csv";
    private static final String INVALID = "VALIDATION_ERROR, INVALID_PERIOD ou INVALID_AMOUNT_RANGE";

    private final TransactionService transactions;

    TransactionController(TransactionService transactions) {
        this.transactions = transactions;
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Mes transactions, de la plus récente à la plus ancienne")
    @ApiResponse(responseCode = "200", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = INVALID + ", ou INVALID_CURSOR", content = @Content)
    TransactionPageDto search(@CurrentCustomer UUID customerId, @Valid @ParameterObject TransactionQuery query,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "30") @Min(1) @Max(100) int limit) {
        return TransactionPageDto.from(transactions.search(customerId, query.toFilter(), cursor, limit));
    }

    @GetMapping(path = "/{transactionId}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Détail")
    @ApiResponse(responseCode = "200", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "TRANSACTION_NOT_FOUND", content = @Content)
    TransactionDto get(@CurrentCustomer UUID customerId, @PathVariable UUID transactionId) {
        return TransactionDto.from(transactions.get(customerId, transactionId));
    }

    @GetMapping(path = "/export.csv", produces = CSV)
    @Operation(summary = "Export CSV, mêmes filtres, 10 000 lignes au maximum (les plus récentes)")
    @ApiResponse(responseCode = "200", content = @Content(mediaType = CSV, schema = @Schema(type = "string")))
    @ApiResponse(responseCode = "400", description = INVALID, content = @Content)
    void export(@CurrentCustomer UUID customerId, @Valid @ParameterObject TransactionQuery query,
            HttpServletResponse response) {
        TransactionFilter filter = query.toFilter();
        response.setContentType(CSV + ";charset=UTF-8");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.attachment().filename("transactions.csv").build().toString());
        try {
            Writer writer = new BufferedWriter(
                    new OutputStreamWriter(response.getOutputStream(), StandardCharsets.UTF_8));
            transactions.export(customerId, filter, new TransactionCsv(writer)::write);
            writer.flush();
        } catch (IOException | UncheckedIOException disconnected) {
            // Plus personne à qui répondre : ce n'est pas une erreur du serveur.
            log.info("Export interrompu par le client");
        }
    }
}
