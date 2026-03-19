package com.collabflow.task.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.collabflow.task.model.Task;

class KanbanPositionServiceTest {

    private Task task(long position) {
        Task task = new Task();
        task.setPosition(position);
        return task;
    }

    @Test
    void appendsAfterMaxPosition() {
        assertEquals(1000L, KanbanPositionService.appendPosition(List.of()));
        assertEquals(3000L, KanbanPositionService.appendPosition(List.of(task(1000L), task(2000L))));
    }

    @Test
    void midpointExistsOnlyWhenGapAllows() {
        assertEquals(1500L, KanbanPositionService.midpoint(1000L, 2000L).orElseThrow());
        assertTrue(KanbanPositionService.midpoint(1000L, 1001L).isEmpty());
    }

    @Test
    void collisionRebalancesColumnWithMovedTaskInsertedAtCollisionIndex() {
        Task first = task(1000L);
        Task second = task(2000L);
        Task moving = new Task();

        long resolved = KanbanPositionService.resolvePosition(List.of(first, second), 2000L, moving);

        assertEquals(2000L, resolved);
        assertEquals(1000L, first.getPosition());
        assertEquals(2000L, moving.getPosition());
        assertEquals(3000L, second.getPosition());
    }

    @Test
    void nonCollidingRequestedPositionIsUsedAsIs() {
        Task moving = new Task();
        long resolved = KanbanPositionService.resolvePosition(List.of(task(1000L)), 1500L, moving);
        assertEquals(1500L, resolved);
    }
}
