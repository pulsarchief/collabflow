package com.collabflow.task.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigInteger;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.NoResultException;
import jakarta.persistence.Query;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class ProjectEventSequenceAllocatorTest {

    private final EntityManager entityManager = mock(EntityManager.class);
    private final Query query = mock(Query.class);
    private final ProjectEventSequenceAllocator allocator = new ProjectEventSequenceAllocator();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(allocator, "entityManager", entityManager);
        when(entityManager.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
    }

    @Test
    void returnsNextSequenceFromReturningClause() {
        UUID workspaceId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        when(query.getSingleResult()).thenReturn(BigInteger.valueOf(42L));

        var sequence = allocator.allocate(workspaceId, projectId);

        assertEquals(42L, sequence.orElseThrow());
        verify(query).setParameter("projectId", projectId);
        verify(query).setParameter("workspaceId", workspaceId);
    }

    @Test
    void returnsEmptyWhenNoProjectRowMatches() {
        when(query.getSingleResult()).thenThrow(new NoResultException());

        assertTrue(allocator.allocate(UUID.randomUUID(), UUID.randomUUID()).isEmpty());
    }

    @Test
    void usesAtomicUpdateReturningSql() {
        when(query.getSingleResult()).thenReturn(BigInteger.ONE);

        allocator.allocate(UUID.randomUUID(), UUID.randomUUID());

        var captor = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(entityManager).createNativeQuery(captor.capture());
        assertEquals(
                "UPDATE projects SET event_sequence = event_sequence + 1 "
                        + "WHERE id = :projectId AND workspace_id = :workspaceId RETURNING event_sequence",
                captor.getValue());
    }
}
