package com.claims.backend.repository;

import com.claims.backend.model.Market;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MarketRepository extends JpaRepository<Market, String> {
}
