package com.ridex.onboarding.infrastructure;

import com.ridex.onboarding.application.ConcurrentUpdateException;
import com.ridex.onboarding.application.ConflictException;
import com.ridex.onboarding.application.DriverRepository;
import com.ridex.onboarding.domain.CheckOutcome;
import com.ridex.onboarding.domain.Document;
import com.ridex.onboarding.domain.DocumentStatus;
import com.ridex.onboarding.domain.DocumentType;
import com.ridex.onboarding.domain.Driver;
import com.ridex.onboarding.domain.OnboardingStatus;
import com.ridex.onboarding.domain.StatusHistoryEntry;
import com.ridex.onboarding.domain.Vehicle;
import com.ridex.onboarding.domain.VehicleType;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * PostgreSQL adapter. Optimistic locking is a conditional UPDATE on the version column; uniqueness
 * (phone, email, vehicle registration) is enforced by database constraints; the audit history is
 * append-only; the licence number is encrypted before it is written.
 */
public class JdbcDriverRepository implements DriverRepository {
    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate namedJdbc;
    private final TransactionTemplate tx;
    private final FieldEncryptor encryptor;

    public JdbcDriverRepository(JdbcTemplate jdbc, PlatformTransactionManager txManager, FieldEncryptor encryptor) {
        this.jdbc = jdbc;
        this.namedJdbc = new NamedParameterJdbcTemplate(jdbc);
        this.tx = new TransactionTemplate(txManager);
        this.encryptor = encryptor;
    }

    // ------------------------------------------------------------------ writes

    @Override
    public Driver save(Driver driver) {
        long expected = driver.version();
        try {
            tx.executeWithoutResult(status -> write(driver, expected));
        } catch (DuplicateKeyException ex) {
            throw new ConflictException("phone, email or vehicle registration is already registered");
        }
        driver.assignVersion(expected + 1);
        return driver;
    }

    private void write(Driver d, long expected) {
        String licence = encryptor.encrypt(d.licenceNumber());
        if (expected == 0) {
            jdbc.update("INSERT INTO drivers (id, phone, email, full_name, city, licence_number, licence_expiry, "
                            + "status, check_outcome, check_detail, version, created_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?)",
                    d.id(), d.phone(), d.email(), d.fullName(), d.city(), licence, date(d.licenceExpiry()),
                    d.status().name(), name(d.checkOutcome()), d.checkDetail(), Timestamp.from(d.createdAt()));
        } else {
            int rows = jdbc.update("UPDATE drivers SET full_name = ?, city = ?, licence_number = ?, "
                            + "licence_expiry = ?, status = ?, check_outcome = ?, check_detail = ?, "
                            + "version = version + 1 WHERE id = ? AND version = ?",
                    d.fullName(), d.city(), licence, date(d.licenceExpiry()), d.status().name(),
                    name(d.checkOutcome()), d.checkDetail(), d.id(), expected);
            if (rows == 0) {
                throw new ConcurrentUpdateException("Driver " + d.id() + " was modified by someone else; reload and retry");
            }
        }
        for (Document doc : d.documents()) {
            jdbc.update("INSERT INTO documents (id, driver_id, type, file_ref, expiry_date, version, status, uploaded_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT (id) DO UPDATE SET status = EXCLUDED.status",
                    doc.id(), d.id(), doc.type().name(), doc.fileRef(), date(doc.expiryDate()), doc.version(),
                    doc.status().name(), Timestamp.from(doc.uploadedAt()));
        }
        for (Vehicle v : d.vehicles()) {
            jdbc.update("INSERT INTO vehicles (id, driver_id, type, registration_number, model) "
                            + "VALUES (?, ?, ?, ?, ?) ON CONFLICT (id) DO NOTHING",
                    v.id(), d.id(), v.type().name(), v.registrationNumber(), v.model());
        }
        List<StatusHistoryEntry> history = d.history();
        for (int seq = 0; seq < history.size(); seq++) {
            StatusHistoryEntry h = history.get(seq);
            jdbc.update("INSERT INTO status_history (driver_id, seq, from_status, to_status, actor, reason, occurred_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT (driver_id, seq) DO NOTHING",
                    d.id(), seq, name(h.from()), h.to().name(), h.actor(), h.reason(), Timestamp.from(h.at()));
        }
    }

    // ------------------------------------------------------------------ reads

    @Override
    public Optional<Driver> findById(UUID id) {
        return hydrateAll(jdbc.query("SELECT * FROM drivers WHERE id = ?", (rs, i) -> row(rs), id))
                .stream().findFirst();
    }

    @Override
    public List<Driver> findByStatus(OnboardingStatus status) {
        return hydrateAll(jdbc.query("SELECT * FROM drivers WHERE status = ? ORDER BY created_at",
                (rs, i) -> row(rs), status.name()));
    }

    @Override
    public List<Driver> findAll() {
        return hydrateAll(jdbc.query("SELECT * FROM drivers ORDER BY created_at", (rs, i) -> row(rs)));
    }

    @Override
    public boolean existsByPhone(String phone) {
        return exists("SELECT EXISTS (SELECT 1 FROM drivers WHERE phone = ?)", phone);
    }

    @Override
    public boolean existsByEmail(String email) {
        return exists("SELECT EXISTS (SELECT 1 FROM drivers WHERE email = ?)", email);
    }

    @Override
    public boolean vehicleRegistrationInUse(String registrationNumber) {
        return exists("SELECT EXISTS (SELECT 1 FROM vehicles WHERE registration_number = ?)", registrationNumber);
    }

    private boolean exists(String sql, Object arg) {
        return Boolean.TRUE.equals(jdbc.queryForObject(sql, Boolean.class, arg));
    }

    // ------------------------------------------------------------------ mapping

    private record Row(UUID id, String phone, String email, Instant createdAt, String fullName, String city,
                       String licence, LocalDate licenceExpiry, OnboardingStatus status, CheckOutcome outcome,
                       String detail, long version) { }

    private Row row(ResultSet rs) throws SQLException {
        String outcome = rs.getString("check_outcome");
        Date expiry = rs.getDate("licence_expiry");
        return new Row(rs.getObject("id", UUID.class), rs.getString("phone"), rs.getString("email"),
                rs.getTimestamp("created_at").toInstant(), rs.getString("full_name"), rs.getString("city"),
                encryptor.decrypt(rs.getString("licence_number")), expiry == null ? null : expiry.toLocalDate(),
                OnboardingStatus.valueOf(rs.getString("status")),
                outcome == null ? null : CheckOutcome.valueOf(outcome), rs.getString("check_detail"),
                rs.getLong("version"));
    }

    /** Batch-loads child rows in 3 queries to avoid N+1 round trips. */
    private List<Driver> hydrateAll(List<Row> rows) {
        if (rows.isEmpty()) return List.of();
        List<UUID> ids = rows.stream().map(Row::id).toList();
        Map<String, Object> params = Map.of("ids", ids);

        Map<UUID, List<Document>> docsByDriver = new HashMap<>();
        namedJdbc.query(
                "SELECT * FROM documents WHERE driver_id IN (:ids) ORDER BY uploaded_at, version",
                params,
                rs -> {
                    UUID driverId = rs.getObject("driver_id", UUID.class);
                    Date exp = rs.getDate("expiry_date");
                    docsByDriver.computeIfAbsent(driverId, k -> new ArrayList<>()).add(
                            new Document(rs.getObject("id", UUID.class), DocumentType.valueOf(rs.getString("type")),
                                    rs.getString("file_ref"), exp == null ? null : exp.toLocalDate(),
                                    rs.getInt("version"), DocumentStatus.valueOf(rs.getString("status")),
                                    rs.getTimestamp("uploaded_at").toInstant()));
                });

        Map<UUID, List<Vehicle>> vehiclesByDriver = new HashMap<>();
        namedJdbc.query(
                "SELECT * FROM vehicles WHERE driver_id IN (:ids) ORDER BY registration_number",
                params,
                rs -> {
                    UUID driverId = rs.getObject("driver_id", UUID.class);
                    vehiclesByDriver.computeIfAbsent(driverId, k -> new ArrayList<>()).add(
                            new Vehicle(rs.getObject("id", UUID.class), VehicleType.valueOf(rs.getString("type")),
                                    rs.getString("registration_number"), rs.getString("model")));
                });

        Map<UUID, List<StatusHistoryEntry>> historyByDriver = new HashMap<>();
        namedJdbc.query(
                "SELECT * FROM status_history WHERE driver_id IN (:ids) ORDER BY seq",
                params,
                rs -> {
                    UUID driverId = rs.getObject("driver_id", UUID.class);
                    String from = rs.getString("from_status");
                    historyByDriver.computeIfAbsent(driverId, k -> new ArrayList<>()).add(
                            new StatusHistoryEntry(from == null ? null : OnboardingStatus.valueOf(from),
                                    OnboardingStatus.valueOf(rs.getString("to_status")), rs.getString("actor"),
                                    rs.getString("reason"), rs.getTimestamp("occurred_at").toInstant()));
                });

        return rows.stream().map(r -> Driver.rehydrate(
                r.id(), r.phone(), r.email(), r.createdAt(), r.fullName(), r.city(), r.licence(),
                r.licenceExpiry(), r.status(), r.outcome(), r.detail(),
                docsByDriver.getOrDefault(r.id(), List.of()),
                vehiclesByDriver.getOrDefault(r.id(), List.of()),
                historyByDriver.getOrDefault(r.id(), List.of()),
                r.version())).toList();
    }

    private static Date date(LocalDate d) {
        return d == null ? null : Date.valueOf(d);
    }

    private static String name(Enum<?> e) {
        return e == null ? null : e.name();
    }
}
