package dev.citypulse.ops;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Read-only view of ops.pipeline_run.
 * Used by the backend to display pipeline health and data freshness.
 */
@Entity
@Immutable
@Table(name = "pipeline_run", schema = "ops")
public class PipelineRun {

    @Id
    @Column(name = "run_id")
    private UUID runId;

    @Column(name = "job", nullable = false)
    private String job;

    @Column(name = "git_sha", nullable = false)
    private String gitSha;

    @Column(name = "spark_version", nullable = false)
    private String sparkVersion;

    @Column(name = "sedona_version", nullable = false)
    private String sedonaVersion;

    @Column(name = "method_version", nullable = false)
    private String methodVersion;

    @Column(name = "grid_version", nullable = false)
    private String gridVersion;

    @Column(name = "h3_resolution", nullable = false)
    private Short h3Resolution;

    @Column(name = "snapshot_id", nullable = false)
    private UUID snapshotId;

    @Column(name = "rows_read")
    private Integer rowsRead;

    @Column(name = "rows_valid")
    private Integer rowsValid;

    @Column(name = "rows_rejected")
    private Integer rowsRejected;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "error_message")
    private String errorMessage;

    @Column(name = "started_at", nullable = false)
    private OffsetDateTime startedAt;

    @Column(name = "finished_at")
    private OffsetDateTime finishedAt;

    protected PipelineRun() {}

    public UUID            getRunId()         { return runId;          }
    public String          getJob()           { return job;            }
    public String          getGitSha()        { return gitSha;         }
    public String          getSparkVersion()  { return sparkVersion;   }
    public String          getSedonaVersion() { return sedonaVersion;  }
    public String          getMethodVersion() { return methodVersion;  }
    public String          getGridVersion()   { return gridVersion;    }
    public Short           getH3Resolution()  { return h3Resolution;   }
    public UUID            getSnapshotId()    { return snapshotId;     }
    public Integer         getRowsRead()      { return rowsRead;       }
    public Integer         getRowsValid()     { return rowsValid;      }
    public Integer         getRowsRejected()  { return rowsRejected;   }
    public String          getStatus()        { return status;         }
    public String          getErrorMessage()  { return errorMessage;   }
    public OffsetDateTime  getStartedAt()     { return startedAt;      }
    public OffsetDateTime  getFinishedAt()    { return finishedAt;     }
}
