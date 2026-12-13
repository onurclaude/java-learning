package com.learning.payment.repository;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class OutboxRepository {

    private final JdbcTemplate db;

    public OutboxRepository(JdbcTemplate db) {
        this.db = db;
    }

    public void insert(UUID id, UUID aggregateId, String payload, String trace) {
        db.update("insert into outbox(id,aggregate_id,payload,trace_context) values (?,?,?,?)",
                id, aggregateId, payload, trace);
    }

    public record Pending(UUID id, UUID aggregateId, String payload, String trace, UUID claimId) {
    }

    // Single atomic statement commits before Kafka I/O. Only the head event of an aggregate is eligible.
    public Optional<Pending> claim() {
        UUID claim = UUID.randomUUID();
        return db.query("""
                with candidate as (
                    select o.id from outbox o
                    where o.published_at is null and o.next_attempt_at <= now()
                      and (o.lease_until is null or o.lease_until < now())
                      and not exists (
                          select 1 from outbox earlier
                          where earlier.aggregate_id = o.aggregate_id and earlier.published_at is null
                            and (earlier.created_at, earlier.id) < (o.created_at, o.id)
                      )
                    order by o.created_at, o.id limit 1 for update of o skip locked
                )
                update outbox o set claim_id=?, lease_until=now()+interval '60 seconds', attempts=attempts+1
                from candidate where o.id=candidate.id
                returning o.id,o.aggregate_id,o.payload,o.trace_context,o.claim_id
                """, (rs, n) -> new Pending(
                rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                rs.getString(4), rs.getObject(5, UUID.class)), claim).stream().findFirst();
    }

    public void markPublished(Pending p) {
        db.update("""
                update outbox set published_at=now(),claim_id=null,lease_until=null
                where id=? and claim_id=?
                """, p.id(), p.claimId());
    }

    public void retry(Pending p) {
        db.update("""
                update outbox set claim_id=null,lease_until=null,
                    next_attempt_at=now()+least(attempts,30)*interval '1 second'
                where id=? and claim_id=?
                """, p.id(), p.claimId());
    }

    public long pendingCount() {
        return db.queryForObject("select count(*) from outbox where published_at is null", Long.class);
    }
}
