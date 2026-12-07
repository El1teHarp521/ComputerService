package ru.mirea.computerservice.backend.domain;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "repair_request")
public class RepairRequest extends AuditedVersionedEntity {
    @Id
    private UUID id;

    @Column(name = "external_id", nullable = false, unique = true, updatable = false, length = 32)
    private String externalId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "client_id", nullable = false)
    private Client client;

    @Column(name = "device_type", nullable = false, length = 50)
    private String deviceType;

    @Column(name = "problem_description", nullable = false, length = 1000)
    private String problemDescription;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RequestStatus status = RequestStatus.NEW;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Priority priority = Priority.NORMAL;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal cost = BigDecimal.ZERO;

    @Column(name = "warranty_repair", nullable = false)
    private boolean warrantyRepair;

    @Enumerated(EnumType.STRING)
    @Column(name = "risk_level", nullable = false, length = 20)
    private ServiceRiskLevel riskLevel = ServiceRiskLevel.LOW;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(nullable = false)
    private boolean archived;

    @Column(name = "archived_at")
    private Instant archivedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "archived_by")
    private UserAccount archivedBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by", updatable = false)
    private UserAccount createdBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "updated_by")
    private UserAccount updatedBy;

    @ElementCollection
    @CollectionTable(name = "request_tag", joinColumns = @JoinColumn(name = "request_id"))
    @Column(name = "tag", nullable = false, length = 50)
    private Set<String> tags = new LinkedHashSet<>();

    protected RepairRequest() {
    }

    public RepairRequest(UUID id, String externalId, Client client, String deviceType,
                         String problemDescription, UserAccount creator) {
        this.id = id;
        this.externalId = externalId;
        this.client = client;
        this.deviceType = deviceType;
        this.problemDescription = problemDescription;
        this.createdBy = creator;
        this.updatedBy = creator;
    }

    public UUID getId() { return id; }
    public String getExternalId() { return externalId; }
    public Client getClient() { return client; }
    public void setClient(Client client) { this.client = client; }
    public String getDeviceType() { return deviceType; }
    public void setDeviceType(String deviceType) { this.deviceType = deviceType; }
    public String getProblemDescription() { return problemDescription; }
    public void setProblemDescription(String problemDescription) { this.problemDescription = problemDescription; }
    public RequestStatus getStatus() { return status; }
    public void setStatus(RequestStatus status) { this.status = status; }
    public Priority getPriority() { return priority; }
    public void setPriority(Priority priority) { this.priority = priority; }
    public BigDecimal getCost() { return cost; }
    public void setCost(BigDecimal cost) { this.cost = cost; }
    public boolean isWarrantyRepair() { return warrantyRepair; }
    public void setWarrantyRepair(boolean warrantyRepair) { this.warrantyRepair = warrantyRepair; }
    public ServiceRiskLevel getRiskLevel() { return riskLevel; }
    public void setRiskLevel(ServiceRiskLevel riskLevel) { this.riskLevel = riskLevel; }
    public Instant getCompletedAt() { return completedAt; }
    public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }
    public boolean isArchived() { return archived; }
    public Instant getArchivedAt() { return archivedAt; }
    public UserAccount getArchivedBy() { return archivedBy; }
    public UserAccount getCreatedBy() { return createdBy; }
    public UserAccount getUpdatedBy() { return updatedBy; }
    public void setUpdatedBy(UserAccount updatedBy) { this.updatedBy = updatedBy; }
    public Set<String> getTags() { return tags; }
    public void setTags(Set<String> tags) { this.tags = new LinkedHashSet<>(tags); }

    public void archive(Instant archivedAt, UserAccount actor) {
        this.archived = true;
        this.archivedAt = archivedAt;
        this.archivedBy = actor;
    }

    public void restore() {
        this.archived = false;
        this.archivedAt = null;
        this.archivedBy = null;
    }
}
