package com.grydfynd.financial.ledger.repository;

import com.grydfynd.financial.ledger.entity.AccountingBook;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface AccountingBookRepository extends JpaRepository<AccountingBook, UUID> {
    Optional<AccountingBook> findByBookCode(String bookCode);
}
