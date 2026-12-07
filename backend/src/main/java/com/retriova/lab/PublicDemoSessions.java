package com.retriova.lab;

import java.time.*;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@ConditionalOnProperty(name = "retriova.public-demo", havingValue = "true")
class PublicDemoSessions {
    static final Duration LIFETIME = Duration.ofHours(24);
    private final JdbcTemplate sql;
    private final Map<String, Integer> inFlight = new HashMap<>();

    PublicDemoSessions(JdbcTemplate sql) { this.sql = sql; }

    // One API replica owns admission and cleanup.
    synchronized String create() {
        if (sql.queryForObject("SELECT COUNT(*) FROM public_demo_sessions", Integer.class) >= 500) return null;
        String id = UUID.randomUUID().toString();
        sql.update("INSERT INTO public_demo_sessions(workspace,expires_at) VALUES (?,?)", id,
                now() + LIFETIME.toSeconds());
        return id;
    }

    synchronized boolean enter(String id) {
        boolean active = Boolean.TRUE.equals(sql.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM public_demo_sessions WHERE workspace=? AND expires_at>?)
            """, Boolean.class, id, now()));
        if (active) inFlight.merge(id, 1, Integer::sum);
        return active;
    }

    synchronized void leave(String id) {
        inFlight.computeIfPresent(id, (key, count) -> count == 1 ? null : count - 1);
    }

    synchronized boolean idle(String id) { return !inFlight.containsKey(id); }

    @org.springframework.transaction.annotation.Transactional
    boolean useGlobalBudget(String action, int cap) {
        long window = now() / 60;
        int used = sql.queryForObject("""
            SELECT CASE WHEN window_minute=? THEN used_count ELSE 0 END
            FROM public_demo_budgets WHERE action=? FOR UPDATE
            """, Integer.class, window, action);
        if (used >= cap) return false;
        sql.update("UPDATE public_demo_budgets SET window_minute=?,used_count=? WHERE action=?",
                window, used + 1, action);
        return true;
    }

    boolean useMutation(String id) {
        return sql.update("""
            UPDATE public_demo_sessions SET mutations=mutations+1
            WHERE workspace=? AND expires_at>? AND mutations<60
            """, id, now()) == 1;
    }

    List<String> expired() {
        return sql.queryForList("SELECT workspace FROM public_demo_sessions WHERE expires_at<=? ORDER BY expires_at,workspace LIMIT 20",
                String.class, now());
    }

    void remove(String id) {
        sql.update("DELETE FROM public_demo_sessions WHERE workspace=?", id);
    }

    private long now() { return Instant.now().getEpochSecond(); }
}
