package com.collabflow.task.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import com.collabflow.task.model.Task;

public final class KanbanPositionService {

    public static final long STEP = 1000L;

    private KanbanPositionService() {
    }

    public static long appendPosition(List<Task> column) {
        long max = 0L;
        for (Task task : column) {
            if (task.getPosition() != null) {
                max = Math.max(max, task.getPosition());
            }
        }
        return max + STEP;
    }

    public static Optional<Long> midpoint(long before, long after) {
        if (after - before < 2) {
            return Optional.empty();
        }
        return Optional.of(before + (after - before) / 2);
    }

    public static void rebalance(List<Task> ordered) {
        for (int i = 0; i < ordered.size(); i++) {
            ordered.get(i).setPosition((i + 1) * STEP);
        }
    }

    /**
     * Resolves the position for {@code moving} in a column that excludes {@code moving}.
     * A requested position that collides with an existing task rebalances the whole
     * column, inserting the moving task at the collided neighbour's index.
     */
    public static long resolvePosition(List<Task> columnExcludingMoving, Long requested, Task moving) {
        if (requested == null) {
            return appendPosition(columnExcludingMoving);
        }
        List<Task> ordered = new ArrayList<>(columnExcludingMoving);
        ordered.sort(Comparator.comparing(Task::getPosition,
                Comparator.nullsLast(Comparator.naturalOrder())));
        int collisionIndex = -1;
        for (int i = 0; i < ordered.size(); i++) {
            if (requested.equals(ordered.get(i).getPosition())) {
                collisionIndex = i;
                break;
            }
        }
        if (collisionIndex < 0) {
            return requested;
        }
        ordered.add(collisionIndex, moving);
        rebalance(ordered);
        return moving.getPosition();
    }
}
