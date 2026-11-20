package com.retriova.lab;

import java.util.List;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

interface TraceRepository extends MongoRepository<RequestTrace, String> {
    Optional<RequestTrace> findByWorkspaceAndId(String workspace, String id);
    List<RequestTrace> findTop100ByWorkspaceOrderByCreatedAtDescIdDesc(String workspace);
    void deleteByWorkspace(String workspace);
}
