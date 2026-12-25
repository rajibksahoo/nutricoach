package com.nutricoach.library.dto;

import java.time.LocalDate;
import java.util.List;

/** What a client got done of what was planned over some days. */
public record WorkoutsDoneResponse(
        int planned,
        int done,
        /** Finished without being planned for that day. */
        int extra,
        List<Missed> missed
) {
    public record Missed(String name, LocalDate date) {}
}
