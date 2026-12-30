package com.lakshya.bms.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.Map;

import com.lakshya.bms.entity.Screen;
import com.lakshya.bms.entity.SeatType;
import com.lakshya.bms.entity.Show;
import com.lakshya.bms.entity.Theatre;

public record ShowResponse(Long id, Long movieId, Long theatreId, String theatreName, Long screenId, String screenName,
                           LocalDateTime startTime, LocalDateTime endTime, String zoneId,
                           OffsetDateTime startsAt, Map<SeatType, BigDecimal> prices) {

    // needs the show's movie, screen, theatre and prices loaded (see @EntityGraph in ShowRepository)
    public static ShowResponse from(Show show) {
        Screen screen = show.getScreen();
        Theatre theatre = screen.getTheatre();
        ZoneId zone = theatre.getZoneId();
        return new ShowResponse(
                show.getId(),
                show.getMovie().getId(),
                theatre.getId(),
                theatre.getName(),
                screen.getId(),
                screen.getName(),
                show.getStartTime(),
                show.getStartTime().plusMinutes(show.getMovie().getDurationMinutes()),   // endTime is derived
                zone.getId(),
                show.getStartTime().atZone(zone).toOffsetDateTime(),   // the exact moment: 2027-01-10T21:30+05:30
                new EnumMap<>(show.getPrices()));   // EnumMap: always CLASSIC, PRIME, RECLINER order
    }
}