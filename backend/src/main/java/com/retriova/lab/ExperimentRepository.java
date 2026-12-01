package com.retriova.lab;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.*;
import static com.retriova.lab.ApiModels.*;

interface ExperimentRepository extends JpaRepository<Experiment, String> {
    Optional<Experiment> findByWorkspaceAndId(String workspace, String id);
    List<Experiment> findTop100ByWorkspaceOrderByCreatedAtDescIdDesc(String workspace);

    interface Totals {
        long getTotal();
        long getSuccessful();
        long getFailed();
        long getDuplicates();
        long getPrevented();

        default Stats stats() {
            return new Stats(getTotal(), getSuccessful(), getFailed(), getDuplicates(), getPrevented());
        }
    }

    @Query(value = """
        SELECT COUNT(*) AS total,
               COALESCE(SUM(state = 'PASSED'), 0) AS successful,
               COALESCE(SUM(state = 'FAILED'), 0) AS failed,
               COALESCE(SUM(GREATEST(recorded_orders - 1, 0)), 0) AS duplicates,
               COALESCE(SUM(prevented), 0) AS prevented
        FROM experiments WHERE workspace = :workspace
        """, nativeQuery = true)
    Totals totals(String workspace);

    @Modifying
    @Query("delete from Experiment e where e.workspace = :workspace")
    void deleteWorkspace(String workspace);
}
