package com.example.dispatch.persistence;

import com.example.dispatch.domain.IncidentStatus;
import com.example.dispatch.domain.IncidentType;

/** Filters for the paginated history query. Null means "any". */
public record HistoryFilter(IncidentType type, IncidentStatus status, Long from, Long to, int page, int size,
                            boolean liveOnly) {
    public HistoryFilter {
        if (page < 0) page = 0;
        if (size <= 0 || size > 200) size = 25;
    }

    /** All incidents, including the seeded simulated history. */
    public HistoryFilter(IncidentType type, IncidentStatus status, Long from, Long to, int page, int size) {
        this(type, status, from, to, page, size, false);
    }
}
