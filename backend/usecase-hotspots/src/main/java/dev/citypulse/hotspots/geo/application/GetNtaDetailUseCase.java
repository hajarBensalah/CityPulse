package dev.citypulse.hotspots.geo.application;

import dev.citypulse.hotspots.geo.domain.model.NtaDetail;
import dev.citypulse.hotspots.geo.domain.model.NtaNotFoundException;
import dev.citypulse.hotspots.geo.domain.port.GeoQueryPort;
import org.springframework.stereotype.Service;

@Service
public class GetNtaDetailUseCase {

    /** Upper bound on the Douglas-Peucker tolerance, in degrees. */
    static final double MAX_SIMPLIFY_DEG = 0.01;

    private final GeoQueryPort port;

    public GetNtaDetailUseCase(GeoQueryPort port) {
        this.port = port;
    }

    /**
     * @param ntaCode  NTA primary key
     * @param simplify optional simplification tolerance in degrees (null = none),
     *                 bounded to [0, 0.01]
     * @throws IllegalArgumentException if simplify is out of range
     * @throws NtaNotFoundException     if the NTA is absent from ref.nta
     */
    public NtaDetail execute(String ntaCode, Double simplify) {
        double tolerance = (simplify == null) ? 0.0 : simplify;
        if (tolerance < 0 || tolerance > MAX_SIMPLIFY_DEG) {
            throw new IllegalArgumentException(
                    "simplify must be between 0 and " + MAX_SIMPLIFY_DEG + " degrees. Got: " + simplify);
        }
        return port.findNtaDetail(ntaCode, tolerance)
                .orElseThrow(() -> new NtaNotFoundException(ntaCode));
    }
}
