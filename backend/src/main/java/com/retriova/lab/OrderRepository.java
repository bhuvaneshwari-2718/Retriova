package com.retriova.lab;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.*;

interface OrderRepository extends JpaRepository<DemoOrder, Long> {
    Optional<DemoOrder> findByWorkspaceAndRequestScopeAndRequestKey(String workspace, String scope, String key);
    List<DemoOrder> findByWorkspaceAndExperimentIdOrderById(String workspace, String experimentId);

    @Modifying
    @Query("delete from DemoOrder o where o.workspace = :workspace")
    void deleteWorkspace(String workspace);
}
