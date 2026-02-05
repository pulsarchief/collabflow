package com.collabflow.user.repo;

import com.collabflow.user.model.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {
    Optional<User> findByEmail(String email);

    // Case-insensitive lookup so accounts created before email normalization remain usable.
    Optional<User> findByEmailIgnoreCase(String email);
}