package com.novabank.accounts.api;

import com.novabank.accounts.application.PocketView;
import com.novabank.accounts.domain.Pocket;
import com.novabank.accounts.domain.PocketStatus;
import com.novabank.shared.api.Money;
import com.novabank.shared.api.MoneyDto;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

@Schema(name = "Pocket")
record PocketDto(UUID id, String name, MoneyDto balance, MoneyDto goalAmount, PocketStatus status) {

    static PocketDto from(PocketView view) {
        Pocket pocket = view.pocket();
        Money goal = pocket.goal();
        return new PocketDto(pocket.id(), pocket.name(), MoneyDto.from(view.balance()),
                goal == null ? null : MoneyDto.from(goal), pocket.status());
    }
}
