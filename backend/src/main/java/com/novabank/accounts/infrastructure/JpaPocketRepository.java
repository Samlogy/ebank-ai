package com.novabank.accounts.infrastructure;

import com.novabank.accounts.domain.Pocket;
import com.novabank.accounts.domain.PocketRepository;
import java.util.UUID;
import org.springframework.data.repository.Repository;

interface JpaPocketRepository extends PocketRepository, Repository<Pocket, UUID> {
}
