package dev.citypulse.hotspots.geo.application;

import dev.citypulse.hotspots.geo.domain.model.Nta;
import dev.citypulse.hotspots.geo.domain.port.GeoQueryPort;
import dev.citypulse.kernel.Borough;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class GetNtasUseCase {

    private final GeoQueryPort port;

    public GetNtasUseCase(GeoQueryPort port) {
        this.port = port;
    }

    /**
     * @param rawBorough optional borough filter (case-insensitive); null/blank = all
     * @throws IllegalArgumentException if a non-blank borough is not one of the five
     */
    public List<Nta> execute(String rawBorough) {
        String borough = (rawBorough == null || rawBorough.isBlank())
                ? null
                : Borough.fromValue(rawBorough).value();
        return port.findNtas(borough);
    }
}
