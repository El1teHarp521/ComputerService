package ru.mirea.computerservice.backend.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ru.mirea.computerservice.backend.config.AppProperties;
import ru.mirea.computerservice.backend.domain.*;
import ru.mirea.computerservice.backend.dto.ImportDtos.ImportMode;
import ru.mirea.computerservice.backend.dto.RepairRequestDtos.BulkAction;
import ru.mirea.computerservice.backend.dto.RepairRequestDtos.Card;
import ru.mirea.computerservice.backend.dto.RepairRequestDtos.Input;
import ru.mirea.computerservice.backend.error.*;
import ru.mirea.computerservice.backend.repository.*;
import ru.mirea.computerservice.backend.security.CurrentUserService;

import java.time.Instant;
import java.util.*;

@Service
@Transactional
public class RepairRequestService {
    private final RepairRequestRepository requests;
    private final ClientRepository clients;
    private final CurrentUserService current;
    private final AuditService audit;
    private final ServiceRiskCalculator risk;
    private final AppProperties properties;

    public RepairRequestService(RepairRequestRepository requests, ClientRepository clients,
                                CurrentUserService current, AuditService audit, ServiceRiskCalculator risk,
                                AppProperties properties) {
        this.requests = requests;
        this.clients = clients;
        this.current = current;
        this.audit = audit;
        this.risk = risk;
        this.properties = properties;
    }

    @Transactional(readOnly = true)
    public Page<Card> list(Specification<RepairRequest> filter, Pageable page) {
        return requests.findAll(filter, page).map(RepairRequestMapper::toCard);
    }

    @Transactional(readOnly = true)
    public Card get(UUID id) {
        return RepairRequestMapper.toCard(require(id));
    }

    public Card create(Input input) {
        Input normalized = normalize(input);
        RepairRequest request = new RepairRequest(UUID.randomUUID(), normalized.externalId(),
                activeClient(normalized.clientId()), normalized.deviceType(), normalized.problemDescription(),
                current.requireEntity());
        apply(request, normalized);
        return save(request, "REQUEST_CREATED", "Создана заявка");
    }

    public Card update(UUID id, Input input) {
        RepairRequest request = require(id);
        Validation.version(input.version(), request.getVersion());
        return update(request, normalize(input));
    }

    private Card update(RepairRequest request, Input input) {
        checkUpdate(request, input);
        if (!request.getClient().getId().equals(input.clientId())) request.setClient(activeClient(input.clientId()));
        request.setDeviceType(input.deviceType());
        request.setProblemDescription(input.problemDescription());
        request.setUpdatedBy(current.requireEntity());
        apply(request, input);
        return save(request, "REQUEST_UPDATED", "Изменена заявка");
    }

    private static void checkUpdate(RepairRequest request, Input input) {
        if (request.isArchived()) throw new ConflictException("Заявка в архиве");
        if (!input.externalId().equals(request.getExternalId()))
            throw new ConflictException("Внешний код неизменяем");
        checkTransition(request, input.status());
    }

    private static void checkTransition(RepairRequest request, RequestStatus status) {
        RequestStatus previous = request.getStatus();
        if (previous != status && (previous == RequestStatus.DONE || previous == RequestStatus.CANCELLED))
            throw new ConflictException("Нельзя изменить конечный статус заявки");
    }

    private static void apply(RepairRequest request, Input input) {
        setStatus(request, input.status());
        request.setPriority(input.priority());
        request.setCost(input.cost());
        request.setWarrantyRepair(input.warrantyRepair());
        request.setTags(input.tags());
    }

    private static void setStatus(RepairRequest request, RequestStatus status) {
        checkTransition(request, status);
        if (status == RequestStatus.DONE && request.getCompletedAt() == null) request.setCompletedAt(Instant.now());
        request.setStatus(status);
    }

    static Input normalize(Input input) {
        Set<String> tags = new LinkedHashSet<>();
        if (input.tags() != null) {
            for (String value : input.tags()) tags.add(normalizeTag(value));
        }
        checkTagCount(tags);
        return new Input(code(input.externalId()), Validation.required(input.clientId(), "Клиент"),
                Validation.deviceType(input.deviceType()), Validation.description(input.problemDescription()),
                Validation.required(input.status(), "Статус"), Validation.required(input.priority(), "Приоритет"),
                Validation.cost(input.cost()), input.warrantyRepair(), tags, input.version());
    }

    static String normalizeTag(String value) {
        String tag = Validation.requiredText(value, "Тег", 50);
        if (tag.contains("|")) throw new BadRequestException("Тег содержит разделитель CSV");
        return tag;
    }

    private static void checkTagCount(Set<String> tags) {
        if (tags.size() > 20) throw new BadRequestException("Допустимо не более 20 тегов");
    }

    @Transactional(readOnly = true)
    public void checkImportRow(Input normalized, ImportMode mode) {
        RepairRequest existing = findImportTarget(normalized.externalId(), mode);
        if (existing != null) checkUpdate(existing, normalized);
        if (existing == null || !existing.getClient().getId().equals(normalized.clientId())) {
            requireActive(clients.findById(normalized.clientId()));
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean importRow(Input normalized, ImportMode mode) {
        RepairRequest existing = findImportTarget(normalized.externalId(), mode);
        if (existing == null) {
            create(normalized);
            return true;
        }
        update(existing, normalized);
        return false;
    }

    private RepairRequest findImportTarget(String externalId, ImportMode mode) {
        RepairRequest existing = requests.findByExternalId(externalId).orElse(null);
        if (existing != null && mode == ImportMode.CREATE_ONLY)
            throw new ConflictException("Заявка с таким внешним кодом уже существует");
        return existing;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void bulkItem(UUID id, BulkAction action, RequestStatus status, String tag) {
        switch (action) {
            case ARCHIVE -> archive(id);
            case RESTORE -> restore(id);
            case SET_STATUS, ADD_TAG, REMOVE_TAG -> {
                RepairRequest request = require(id);
                if (request.isArchived()) throw new ConflictException("Заявка в архиве");
                if (action == BulkAction.SET_STATUS) {
                    setStatus(request, status);
                } else {
                    Set<String> tags = new LinkedHashSet<>(request.getTags());
                    if (action == BulkAction.ADD_TAG) tags.add(tag);
                    else tags.remove(tag);
                    checkTagCount(tags);
                    request.setTags(tags);
                }
                request.setUpdatedBy(current.requireEntity());
                save(request, "REQUEST_UPDATED", "Изменена заявка");
            }
        }
    }

    public void archive(UUID id) {
        RepairRequest r = require(id);
        if (r.isArchived()) throw new ConflictException("Заявка уже в архиве");
        UserAccount actor = current.requireEntity();
        r.archive(Instant.now(), actor);
        r.setUpdatedBy(actor);
        save(r, "REQUEST_ARCHIVED", "Заявка в архиве");
    }

    public Card restore(UUID id) {
        RepairRequest r = require(id);
        if (!r.isArchived()) throw new ConflictException("Заявка отсутствует в архиве");
        r.restore();
        r.setUpdatedBy(current.requireEntity());
        return save(r, "REQUEST_RESTORED", "Заявка восстановлена");
    }

    public void permanentDelete(UUID id, String confirmation) {
        if (!properties.permanentDeleteEnabled() || !"PERMANENTLY_DELETE".equals(confirmation))
            throw new BadRequestException("Требуются разрешение сервера и подтверждение удаления");
        RepairRequest r = require(id);
        if (!r.isArchived()) throw new ConflictException("Сначала архивируйте заявку");
        requests.delete(r);
        audit.record("REQUEST_DELETED", "REPAIR_REQUEST", id, "Заявка удалена", Map.of());
    }

    private Card save(RepairRequest r, String event, String summary) {
        r.setRiskLevel(risk.calculate(r.getStatus(), r.getPriority()));
        RepairRequest saved = requests.saveAndFlush(r);
        audit.record(event, "REPAIR_REQUEST", saved.getId(), summary, Map.of("status", saved.getStatus()));
        return RepairRequestMapper.toCard(saved);
    }

    private RepairRequest require(UUID id) {
        return requests.findById(id).orElseThrow(() -> new NotFoundException("Заявка не найдена"));
    }

    private Client activeClient(UUID id) {
        return requireActive(clients.findForUpdateById(id));
    }

    private static Client requireActive(Optional<Client> result) {
        Client c = result.orElseThrow(() -> new NotFoundException("Клиент не найден"));
        if (!c.isActive()) throw new BadRequestException("Клиент отключён");
        return c;
    }

    static String code(String value) {
        String code = Validation.requiredText(value, "Внешний код", 32).toUpperCase(Locale.ROOT);
        if (!code.matches("REQ-[0-9]{4}-[0-9]{4,}")) throw new BadRequestException("Неверный формат внешнего кода");
        return code;
    }
}
