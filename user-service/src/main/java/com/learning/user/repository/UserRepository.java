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
                "insert into users(id,username,email,display_name) values(?,?,?,?) on conflict(id) do nothing",
                user.id(), user.username(), user.email(), user.displayName()
        );
    }

    public void updateDisplayName(UUID id, String displayName) {
        db.update("update users set display_name=?,updated_at=now() where id=?", displayName, id);
    }

    public void delete(UUID id) {
        db.update("delete from users where id=?", id);
    }
}
