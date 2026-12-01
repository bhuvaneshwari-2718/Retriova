package com.retriova.lab;

import java.time.Instant;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;
import static com.retriova.lab.ApiModels.*;

@Document("request_traces")
@CompoundIndex(name = "workspace_history", def = "{'workspace': 1, 'createdAt': -1}")
record RequestTrace(@Id String id, String workspace, Instant createdAt, List<Event> events, String source) {
    @org.springframework.data.annotation.PersistenceCreator
    RequestTrace {}

    RequestTrace(String id, String workspace, Instant createdAt, List<Event> events) {
        this(id, workspace, createdAt, events, "demo");
    }
}
