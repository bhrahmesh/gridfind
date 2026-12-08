package com.grydfynd.auth.repository;

import com.grydfynd.auth.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserRepository extends JpaRepository<User, UUID> {

    @Query("SELECT u FROM User u WHERE LOWER(u.email) = LOWER(:email) AND u.deletedAt IS NULL")
    Optional<User> findByEmailActive(String email);

    @Query("SELECT CASE WHEN COUNT(u) > 0 THEN true ELSE false END FROM User u WHERE LOWER(u.email) = LOWER(:email) AND u.deletedAt IS NULL")
    boolean existsByEmailActive(String email);

    @Query("""
        SELECT u FROM User u
        WHERE u.deletedAt IS NULL
          AND u.accountStatus = com.grydfynd.auth.enums.AccountStatus.ACTIVE
          AND u.phone IS NOT NULL
          AND (u.phone = :rawPhone OR REPLACE(REPLACE(REPLACE(u.phone, ' ', ''), '-', ''), '+', '') = :normalizedDigits)
        """)
    List<User> findActiveByExactPhone(@Param("rawPhone") String rawPhone, @Param("normalizedDigits") String normalizedDigits);
}
