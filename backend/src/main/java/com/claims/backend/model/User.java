package com.claims.backend.model;

import com.claims.backend.model.enums.UserStatus;
import com.claims.backend.model.enums.UserType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/**
 * A claimant, a staff member or the SYSTEM user, all in one table (D1).
 *
 * <p>Table {@code users}. Related rows are referenced by id only, with no JPA associations.
 */
@Entity
@Table(name = "users")
public class User extends AuditableEntity {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Column(updatable = false, nullable = false)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private UserType userType;

    /** Unique, case-insensitive. */
    @Column(nullable = false, unique = true)
    private String email;

    /** BCrypt hash of the sign-in password (D26). Null for the SYSTEM user, who can't sign in. */
    private String passwordHash;

    @Column(nullable = false)
    private String fullName;

    /** E.164 format. */
    private String phone;

    /** Market code. */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, columnDefinition = "char(2)")
    private String homeMarket;

    /** Staff only. */
    @Column(unique = true)
    private String employeeCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private UserStatus status;

    private Instant lastLoginAt;

    /** Written into each access token; bumped on password change to withdraw older tokens. */
    @Column(nullable = false)
    private int tokenVersion;

    public UUID getId() {
        return id;
    }

    public UserType getUserType() {
        return userType;
    }

    public void setUserType(UserType userType) {
        this.userType = userType;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public int getTokenVersion() {
        return tokenVersion;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getHomeMarket() {
        return homeMarket;
    }

    public void setHomeMarket(String homeMarket) {
        this.homeMarket = homeMarket;
    }

    public String getEmployeeCode() {
        return employeeCode;
    }

    public void setEmployeeCode(String employeeCode) {
        this.employeeCode = employeeCode;
    }

    public UserStatus getStatus() {
        return status;
    }

    public void setStatus(UserStatus status) {
        this.status = status;
    }

    public Instant getLastLoginAt() {
        return lastLoginAt;
    }

    public void setLastLoginAt(Instant lastLoginAt) {
        this.lastLoginAt = lastLoginAt;
    }
}
