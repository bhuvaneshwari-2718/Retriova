package com.retriova.target;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface TargetOrderRepository extends JpaRepository<TargetOrder, Long> {
    Optional<TargetOrder> findByWorkspaceAndRunIdAndModeAndIdemKey(String workspace, String run, String mode, String key);
    Optional<TargetOrder> findByWorkspaceAndRunIdAndId(String workspace, String run, long id);
    List<TargetOrder> findByWorkspaceAndRunIdAndModeOrderById(String workspace, String run, String mode);
    void deleteByWorkspace(String workspace);
}
