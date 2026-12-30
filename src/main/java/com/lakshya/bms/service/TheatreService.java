package com.lakshya.bms.service;

import java.time.ZoneId;
import java.util.List;

import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.lakshya.bms.dto.ScreenRequest;
import com.lakshya.bms.dto.ScreenResponse;
import com.lakshya.bms.dto.TheatreRequest;
import com.lakshya.bms.dto.TheatreResponse;
import com.lakshya.bms.entity.Screen;
import com.lakshya.bms.entity.Theatre;
import com.lakshya.bms.exception.ConflictException;
import com.lakshya.bms.exception.ScreenNotFoundException;
import com.lakshya.bms.exception.TheatreNotFoundException;
import com.lakshya.bms.exception.BadRequestException;
import com.lakshya.bms.repository.ScreenRepository;
import com.lakshya.bms.repository.TheatreRepository;

@Service
public class TheatreService {
    private final TheatreRepository theatreRepository;
    private final ScreenRepository screenRepository;

    public TheatreService(TheatreRepository theatreRepository, ScreenRepository screenRepository) {
        this.theatreRepository = theatreRepository;
        this.screenRepository = screenRepository;
    }

    @Transactional
    public TheatreResponse create(TheatreRequest request) {
        String name = request.name().strip();   // " PVR Orion Mall " -> "PVR Orion Mall"
        String city = request.city().strip();
        ZoneId zone = toZone(request.zoneId());
        checkNameFree(name, city, null);
        return TheatreResponse.from(theatreRepository.save(new Theatre(name, city, zone)));
    }

    // all theatres, or only one city's: GET /theatres?city=Bengaluru
    public List<TheatreResponse> findAll(String city) {
        List<Theatre> theatres = (city == null)
                ? theatreRepository.findAll(Sort.by("name"))
                : theatreRepository.findByCityIgnoreCaseOrderByName(city.strip());
        return theatres.stream()                 // a stream: one item at a time through a pipeline
                .map(TheatreResponse::from)      // Theatre -> TheatreResponse
                .toList();                       // collect the results into a List
    }

    public TheatreResponse findById(Long id) {
        return TheatreResponse.from(findOrThrow(id));
    }

    @Transactional
    public TheatreResponse update(Long id, TheatreRequest request) {
        Theatre theatre = findOrThrow(id);
        String name = request.name().strip();
        String city = request.city().strip();
        ZoneId zone = toZone(request.zoneId());
        checkNameFree(name, city, id);   // renaming to its OWN name is fine, to another theatre's is not
        theatre.setName(name);
        theatre.setCity(city);
        theatre.setZoneId(zone);
        return TheatreResponse.from(theatre);   // dirty checking writes the UPDATE at commit
    }

    @Transactional
    public ScreenResponse addScreen(Long theatreId, ScreenRequest request) {
        Theatre theatre = findOrThrow(theatreId);
        String name = request.name().strip();
        if (screenRepository.existsByTheatreIdAndNameIgnoreCase(theatreId, name)) {
            throw new ConflictException("Theatre " + theatreId + " already has a screen named " + name);
        }
        return ScreenResponse.from(screenRepository.save(new Screen(theatre, name)));
    }

    public List<ScreenResponse> findScreens(Long theatreId) {
        if (!theatreRepository.existsById(theatreId)) {   // missing theatre -> 404, not an empty list
            throw new TheatreNotFoundException(theatreId);
        }
        return screenRepository.findByTheatreIdOrderById(theatreId).stream()
                .map(ScreenResponse::from)
                .toList();
    }

    public ScreenResponse findScreen(Long id) {
        return screenRepository.findById(id)
                .map(ScreenResponse::from)
                .orElseThrow(() -> new ScreenNotFoundException(id));
    }

    // rule: one theatre with this name per city (case ignored). ownId: the theatre being renamed, if any
    private void checkNameFree(String name, String city, Long ownId) {
        theatreRepository.findByNameIgnoreCaseAndCityIgnoreCase(name, city)
                .filter(existing -> !existing.getId().equals(ownId))
                .ifPresent(existing -> {
                    throw new ConflictException("Theatre " + existing.getName() + " already exists in "
                            + existing.getCity() + " (id " + existing.getId() + ")");
                });
    }

    // only real region names ("Asia/Kolkata"), not fixed offsets ("+05:30") or abbreviations ("IST"):
    // a region knows its daylight-saving rules, an offset doesn't, and "IST" means 3 different zones
    private static ZoneId toZone(String zoneId) {
        String name = zoneId.strip();
        if (!ZoneId.getAvailableZoneIds().contains(name)) {
            throw new BadRequestException("zoneId must be a time zone name like Asia/Kolkata or America/New_York, not '"
                    + name + "'");
        }
        return ZoneId.of(name);
    }

    private Theatre findOrThrow(Long id) {
        return theatreRepository.findById(id)
                .orElseThrow(() -> new TheatreNotFoundException(id));
    }
}