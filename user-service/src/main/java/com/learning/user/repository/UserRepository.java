package com.learning.user.repository;

import com.learning.user.model.User;
import java.util.List;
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

    public void queueDeletion(UUID id) {
        db.update("insert into user_deletions(id) values(?) on conflict(id) do nothing", id);
    }

    public List<UUID> pendingDeletions() {
        return db.query("""
                select id from user_deletions where completed_at is null and next_attempt_at<=now()
                order by next_attempt_at limit 20
                """, (rs, n) -> rs.getObject(1, UUID.class));
    }

    public void retryDeletion(UUID id) {
        db.update("""
                update user_deletions set attempts=attempts+1,
                    next_attempt_at=now()+least(attempts+1,60)*interval '1 second'
                where id=? and completed_at is null
                """, id);
    }

    public void completeDeletion(UUID id) {
        db.update("""
                with removed as (delete from users where id=? returning id)
                update user_deletions set completed_at=now() where id=?
                """, id, id);
    }

    public void removeDeletedProfiles() {
        db.update("delete from users u using user_deletions d where u.id=d.id and d.completed_at is not null");
    }
}
