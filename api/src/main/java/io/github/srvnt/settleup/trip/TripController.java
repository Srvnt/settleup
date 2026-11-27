package io.github.srvnt.settleup.trip;

import io.github.srvnt.settleup.trip.TripDtos.TripRequest;
import io.github.srvnt.settleup.trip.TripDtos.TripResponse;
import io.github.srvnt.settleup.trip.TripDtos.TripSummary;
import io.github.srvnt.settleup.web.SettlementResponse;
import io.github.srvnt.settleup.web.Strategies;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

/** A user's saved trips. The owner is always the JWT subject, never something the client sends. */
@RestController
@RequestMapping("/api/trips")
public class TripController {

    private final TripService service;

    public TripController(TripService service) {
        this.service = service;
    }

    @GetMapping
    public List<TripSummary> list(@AuthenticationPrincipal Jwt jwt) {
        return service.list(jwt.getSubject());
    }

    @PostMapping
    public ResponseEntity<TripResponse> create(@AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody TripRequest request, UriComponentsBuilder uri) {
        TripResponse trip = service.create(jwt.getSubject(), request);
        return ResponseEntity.created(uri.path("/api/trips/{id}").build(trip.id())).body(trip);
    }

    @GetMapping("/{id}")
    public TripResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return service.get(jwt.getSubject(), id);
    }

    @PutMapping("/{id}")
    public TripResponse update(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
            @Valid @RequestBody TripRequest request) {
        return service.update(jwt.getSubject(), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        service.delete(jwt.getSubject(), id);
    }

    @GetMapping("/{id}/settlement")
    public SettlementResponse settlement(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
            @RequestParam(defaultValue = "auto") String strategy) {
        return service.settlement(jwt.getSubject(), id, Strategies.parse(strategy));
    }
}
