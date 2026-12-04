package cz.fitplanner.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Account identity: login + name. Fitness data lives in the profile module. */
@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(nullable = false)
    private String passwordHash;

    @Column(nullable = false)
    private String firstName;

    @Column(nullable = false)
    private String lastName;

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    /** Set when the account was deleted: name, e-mail and password are gone, the fitness data stays. */
    private Instant deletedAt;

    /** Raised by a password change, so that tokens issued before it stop working. Null = 0. */
    private Integer tokenVersion;

    public int getTokenVersion() {
        return tokenVersion == null ? 0 : tokenVersion;
    }
}
