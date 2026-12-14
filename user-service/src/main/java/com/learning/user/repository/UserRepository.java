package com.learning.user.repository;

import com.learning.user.model.User;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class UserRepository {

    private final JdbcTemplate db;

    public UserRepository(JdbcTemplate db) {
        this.db = db;
    }

    public Optional<User> find(UUID id) {
        return db.query(
                "select id,username,email,display_name from users where id=?",
                (rs, row) -> new User(
                        rs.getObject("id", UUID.class),
                        rs.getString("username"),
                        rs.getString("email"),
                        rs.getString("display_name")),
                id
        ).stream().findFirst();
    }

    public void insert(User user) {
        db.update(
                """
                insert into users(id,username,email,display_name)
                select ?::uuid,?,?,? where not exists(select 1 from user_deletions where id=?)
                on conflict(id) do nothing
                """, user.id(), user.username(), user.email(), user.displayName(), user.id()
        );
    }

    public void updateDisplayName(UUID id, String displayName) {
        db.update("update users set display_name=?,updated_at=now() where id=?", displayName, id);
    }

    public boolean deletionRequested(UUID id) {
        return Boolean.TRUE.equals(db.queryForObject(
                "select exists(select 1 from user_deletions where id=?)", Boolean.class, id));
    }

    public record DeletionClaim(UUID id, UUID claimId) {
    }

    public Optional<DeletionClaim> claimDeletion(UUID id) {
        UUID token = UUID.randomUUID();
        // Create the tombstone and own the first attempt in the same committed statement.
        return db.query("""
                insert into user_deletions(id,claim_id,lease_until)
                values(?,?,now()+interval '60 seconds')
                on conflict(id) do update
                    set claim_id=excluded.claim_id,lease_until=excluded.lease_until
                where user_deletions.completed_at is null
                    and (user_deletions.lease_until is null or user_deletions.lease_until<=now())
                returning id,claim_id
                """, (rs, n) -> new DeletionClaim(rs.getObject(1, UUID.class),
                rs.getObject(2, UUID.class)), id, token).stream().findFirst();
    }

    public Optional<DeletionClaim> claimPendingDeletion() {
        UUID token = UUID.randomUUID();
        return db.query("""
                with candidate as (
                    select id from user_deletions
                    where completed_at is null and next_attempt_at<=now()
                      and (lease_until is null or lease_until<=now())
                    order by next_attempt_at,id limit 1 for update skip locked
                )
                update user_deletions d set claim_id=?,lease_until=now()+interval '60 seconds'
                from candidate where d.id=candidate.id returning d.id,d.claim_id
                """, (rs, n) -> new DeletionClaim(rs.getObject(1, UUID.class),
                rs.getObject(2, UUID.class)), token).stream().findFirst();
    }

    public boolean deletionCompleted(UUID id) {
        return Boolean.TRUE.equals(db.queryForObject("""
                select exists(select 1 from user_deletions where id=? and completed_at is not null)
                """, Boolean.class, id));
    }

    public void retryDeletion(DeletionClaim claim) {
        db.update("""
                update user_deletions set attempts=attempts+1,claim_id=null,lease_until=null,
                    next_attempt_at=now()+least(attempts+1,60)*interval '1 second'
                where id=? and claim_id=? and completed_at is null
                """, claim.id(), claim.claimId());
    }

    public boolean completeDeletion(DeletionClaim claim) {
        // Only the current claimant may finish; profile removal and completion are atomic.
        return Boolean.TRUE.equals(db.queryForObject("""
                with completed as (
                    update user_deletions set completed_at=now(),claim_id=null,lease_until=null
                    where id=? and claim_id=? and completed_at is null returning id
                ), removed as (
                    delete from users u using completed c where u.id=c.id returning u.id
                )
                select exists(select 1 from completed)
                """, Boolean.class, claim.id(), claim.claimId()));
    }

    public void removeDeletedProfiles() {
        db.update("delete from users u using user_deletions d where u.id=d.id and d.completed_at is not null");
    }
}
