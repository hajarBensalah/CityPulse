package dev.citypulse.hotspots.geo.domain.model;

/** Thrown when an NTA code is well-formed but absent from ref.nta (HTTP 404). */
public class NtaNotFoundException extends RuntimeException {
    public NtaNotFoundException(String ntaCode) {
        super("NTA not found: " + ntaCode);
    }
}
