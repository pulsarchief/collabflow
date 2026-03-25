package com.collabflow.common.dto;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EventsResponse {

    private List<TaskEvent> events;
    private long latestSeq;
    private boolean hasMore;
}
