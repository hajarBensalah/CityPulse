package dev.citypulse.hotspots.application;

import dev.citypulse.hotspots.domain.model.CellContext;
import dev.citypulse.hotspots.domain.model.CellNotFoundException;
import dev.citypulse.hotspots.domain.model.CrashPoint;
import dev.citypulse.hotspots.domain.model.WindowRange;
import dev.citypulse.hotspots.domain.port.CrashPointQueryPort;
import dev.citypulse.kernel.CellId;
import dev.citypulse.kernel.Provenance;
import dev.citypulse.kernel.TimeWindow;
import dev.citypulse.kernel.Variable;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the {@link CellSummary} for the cell-detail panel. Aggregation runs in
 * the application layer over the cached per-cell crash list (business logic stays
 * out of SQL); the Gi* standing reuses {@link GetCellGistarUseCase} so the panel
 * and the map agree on the same correction.
 */
@Service
public class GetCellSummaryUseCase {

    private static final int TOP_FACTORS = 5;
    private static final int TOP_STREETS = 3;

    private final CrashPointQueryPort port;
    private final GetWindowsUseCase getWindows;
    private final GetCellGistarUseCase getCellGistar;

    public GetCellSummaryUseCase(CrashPointQueryPort port, GetWindowsUseCase getWindows,
                                 GetCellGistarUseCase getCellGistar) {
        this.port = port;
        this.getWindows = getWindows;
        this.getCellGistar = getCellGistar;
    }

    /**
     * @throws dev.citypulse.kernel.InvalidCellIdException bad cell id format (400)
     * @throws IllegalArgumentException                    bad window/variable (400)
     * @throws CellNotFoundException                       cell absent from ref.h3_cell (404)
     */
    public CellSummary execute(String rawCellId, String rawWindow, String rawVariable) {
        CellId cellId = new CellId(rawCellId);
        TimeWindow window = TimeWindow.fromCode(rawWindow);
        Variable variable = Variable.fromCode(rawVariable);

        CellContext ctx = port.findCellContext(cellId.value())
                .orElseThrow(() -> new CellNotFoundException(cellId.value()));

        WindowRange range = resolveRange(window);
        List<CrashPoint> all = port.findCrashes(cellId.value());
        Provenance provenance = all.isEmpty() ? null : all.getFirst().provenance();

        // Upper bound is the month after the window's last month (first-of-month),
        // so December of a year window is included. Unresolved last36m → all crashes.
        LocalDate upperExclusive = range.resolved() ? range.to().plusMonths(1) : null;
        List<CrashPoint> inWindow = all.stream()
                .filter(c -> !range.resolved()
                        || (!c.crashDate().isBefore(range.from()) && c.crashDate().isBefore(upperExclusive)))
                .toList();

        CellGistarResult g = getCellGistar.execute(cellId.value(), window.code(), variable.code());

        return new CellSummary(
                cellId.value(), window.code(), variable.code(),
                range.from(), range.to(), range.resolved(),
                ctx.ntaCode(), ctx.ntaName(), ctx.borough(),
                inWindow.size(),
                severity(inWindow),
                victims(inWindow),
                top(inWindow, CrashPoint::factor1, TOP_FACTORS),
                top(inWindow, CrashPoint::onStreet, TOP_STREETS),
                hourOfDay(inWindow),
                weekday(inWindow),
                new CellSummary.Gistar(g.hasData(), g.zScore(), g.pValue(), g.significant(),
                        g.hotspot(), g.rank(), g.totalTests(), g.alpha()),
                provenance);
    }

    private WindowRange resolveRange(TimeWindow window) {
        return getWindows.execute().stream()
                .filter(r -> r.code().equals(window.code()))
                .findFirst()
                .orElse(new WindowRange(window.code(), null, null));
    }

    private static CellSummary.Severity severity(List<CrashPoint> crashes) {
        int fatal = 0;
        int injury = 0;
        int noInjury = 0;
        for (CrashPoint c : crashes) {
            switch (c.severity()) {
                case "fatal" -> fatal++;
                case "injury" -> injury++;
                default -> noInjury++;
            }
        }
        return new CellSummary.Severity(fatal, injury, noInjury);
    }

    private static CellSummary.Victims victims(List<CrashPoint> crashes) {
        int killed = 0;
        int injured = 0;
        int ped = 0;
        int cyc = 0;
        int moto = 0;
        for (CrashPoint c : crashes) {
            killed += c.nKilled();
            injured += c.nInjured();
            ped += c.nPedInjured();
            cyc += c.nCycInjured();
            moto += c.nMotoInjured();
        }
        return new CellSummary.Victims(killed, injured, ped, cyc, moto);
    }

    /** Top-N labels by count desc, then label asc; null/blank labels are skipped. */
    private static List<CellSummary.LabelCount> top(
            List<CrashPoint> crashes, java.util.function.Function<CrashPoint, String> field, int n) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (CrashPoint c : crashes) {
            String label = field.apply(c);
            if (label != null && !label.isBlank()) {
                counts.merge(label, 1, Integer::sum);
            }
        }
        return counts.entrySet().stream()
                .map(e -> new CellSummary.LabelCount(e.getKey(), e.getValue()))
                .sorted(Comparator.comparingInt(CellSummary.LabelCount::count).reversed()
                        .thenComparing(CellSummary.LabelCount::label))
                .limit(n)
                .toList();
    }

    private static int[] hourOfDay(List<CrashPoint> crashes) {
        int[] hours = new int[24];
        for (CrashPoint c : crashes) {
            if (c.crashTime() != null) {
                hours[c.crashTime().getHour()]++;
            }
        }
        return hours;
    }

    /** index 0..6 = Monday..Sunday (LocalDate.getDayOfWeek().getValue() is 1..7). */
    private static int[] weekday(List<CrashPoint> crashes) {
        int[] days = new int[7];
        for (CrashPoint c : crashes) {
            days[c.crashDate().getDayOfWeek().getValue() - 1]++;
        }
        return days;
    }
}
