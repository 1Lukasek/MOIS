package cz.fitplanner.profile.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** The body weight of a user on a day. One per user and day, the latest input of the day wins. */
@Entity
@Table(name = "weight_entry",
        uniqueConstraints = @UniqueConstraint(name = "uk_weight_user_day", columnNames = {"user_id", "measured_on"}))
@Getter
@Setter
@NoArgsConstructor
public class WeightEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Account id (users.id), no entity link to the auth module. */
    @Column(nullable = false)
    private Long userId;

    @Column(nullable = false)
    private LocalDate measuredOn;

    @Column(nullable = false, precision = 5, scale = 1)
    private BigDecimal weightKg;

    public WeightEntry(Long userId, LocalDate measuredOn) {
        this.userId = userId;
        this.measuredOn = measuredOn;
    }
}
