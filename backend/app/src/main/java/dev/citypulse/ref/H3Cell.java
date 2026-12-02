package dev.citypulse.ref;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;
import org.locationtech.jts.geom.Polygon;

/**
 * Read-only view of ref.h3_cell.
 * Written by Spark (reference_geo job) via ops.publish(); never mutated by the backend.
 */
@Entity
@Immutable
@Table(name = "h3_cell", schema = "ref")
public class H3Cell {

    @Id
    @Column(name = "cell_id")
    private String cellId;

    @Column(name = "resolution", nullable = false)
    private Short resolution;

    @Column(name = "geom", nullable = false)
    private Polygon geom;

    @Column(name = "nta_code")
    private String ntaCode;

    @Column(name = "borough")
    private String borough;

    @Column(name = "grid_version", nullable = false)
    private String gridVersion;

    protected H3Cell() {}

    public String getCellId()      { return cellId;      }
    public Short  getResolution()  { return resolution;  }
    public Polygon getGeom()       { return geom;        }
    public String getNtaCode()     { return ntaCode;     }
    public String getBorough()     { return borough;     }
    public String getGridVersion() { return gridVersion; }
}
