package com.collabflow.user.repo;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import com.collabflow.user.model.User;

public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByEmailIgnoreCase(String email);

    Page<User> findByEmailContainingIgnoreCaseOrNameContainingIgnoreCase(String email, String name,
            Pageable pageable);

    long countByLockedTrue();
}
