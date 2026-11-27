package com.retriova.lab;

import java.util.List;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

interface TraceRepository extends MongoRepository<RequestTrace, String> {
    Optional<RequestTrace> findByWorkspaceAndId(String workspace, String id);
    @org.springframework.data.mongodb.repository.Query("{'workspace': ?0, 'source': {'$ne': 'connected'}}")
    List<RequestTrace> findDemo(String workspace, org.springframework.data.domain.Pageable page);
    void deleteByWorkspace(String workspace);
}
