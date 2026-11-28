package com.example.dispatch.persistence;

import com.example.dispatch.domain.IncidentStatus;
import com.example.dispatch.domain.IncidentType;

/** Filters for the paginated history query. Null means "any". */
public record HistoryFilter(IncidentType type, IncidentStatus status, Long from, Long to, int page, int size) {
    public HistoryFilter {
        if (page < 0) page = 0;
        if (size <= 0 || size > 200) size = 25;
    }
}
